package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import com.example.data.model.ViewMode
import com.example.ui.components.TuiAnimeGridCard
import com.example.ui.components.TuiAnimeTableRow
import com.example.ui.components.TuiAsciiEmpty
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiPosterImage
import com.example.ui.components.TuiSegBar
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.AppViewModel
import kotlin.math.roundToInt

private enum class ListSort(val label: String) {
    UPDATED("UPDATED"),
    TITLE("TITLE"),
    SCORE("SCORE"),
    PROGRESS("PROGRESS"),
    YEAR("YEAR")
}

@Composable
fun ListScreen(
    appViewModel: AppViewModel,
    initialStatusFilter: LibraryStatus? = null,
    onConsumedPreset: () -> Unit = {},
    onTriggerExportJson: () -> Unit,
    onTriggerExportXml: () -> Unit,
    onTriggerImportJson: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    val allEntries by appViewModel.libraryEntries.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = ALL, 1..5 = LibraryStatus
    var localQuery by remember { mutableStateOf("") }
    var sortBy by remember { mutableStateOf(ListSort.UPDATED) }
    var filterFormat by remember { mutableStateOf<String?>(null) }
    var viewMode by remember(settings.defaultViewMode) { mutableStateOf(settings.defaultViewMode) }
    var actionTarget by remember { mutableStateOf<LibraryEntry?>(null) }

    LaunchedEffect(initialStatusFilter) {
        if (initialStatusFilter != null) {
            selectedTab = LibraryStatus.entries.indexOf(initialStatusFilter) + 1
            onConsumedPreset()
        }
    }

    val counts = remember(allEntries) {
        mapOf(
            0 to allEntries.size,
            1 to allEntries.count { it.status == LibraryStatus.WATCHING },
            2 to allEntries.count { it.status == LibraryStatus.COMPLETED },
            3 to allEntries.count { it.status == LibraryStatus.ON_HOLD },
            4 to allEntries.count { it.status == LibraryStatus.DROPPED },
            5 to allEntries.count { it.status == LibraryStatus.PLAN_TO_WATCH }
        )
    }

    val filtered = remember(allEntries, selectedTab, localQuery, sortBy, filterFormat, settings.titleLanguage) {
        val statusTarget = if (selectedTab == 0) null else LibraryStatus.entries[selectedTab - 1]
        val q = localQuery.trim().lowercase()
        allEntries.asSequence()
            .filter { statusTarget == null || it.status == statusTarget }
            .filter { filterFormat == null || it.format.equals(filterFormat, true) }
            .filter {
                if (q.isEmpty()) true
                else (it.titleRomaji.orEmpty() + " " + it.titleEnglish.orEmpty() + " " + it.titleNative.orEmpty())
                    .lowercase().contains(q)
            }
            .sortedWith(
                when (sortBy) {
                    ListSort.UPDATED -> compareByDescending { it.updatedAt }
                    ListSort.TITLE -> compareBy { it.displayTitle(settings.titleLanguage).lowercase() }
                    ListSort.SCORE -> compareByDescending { it.userScore }
                    ListSort.PROGRESS -> compareByDescending {
                        val tot = it.totalEpisodes ?: 1
                        it.episodesWatched.toFloat() / tot.coerceAtLeast(1)
                    }
                    ListSort.YEAR -> compareByDescending { it.year ?: 0 }
                }
            )
            .toList()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Tabs strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .border(1.dp, colors.line)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val labels = listOf("ALL") + LibraryStatus.entries.map { it.shortLabel }
            labels.forEachIndexed { idx, lbl ->
                TuiChip(
                    label = "$lbl (${counts[idx] ?: 0})",
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx }
                )
            }
        }

        // Local search + sort + export/import bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface2.copy(alpha = 0.4f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .background(colors.bg, RoundedCornerShape(2.dp))
                        .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "> ", style = type.microLabel, color = colors.accent)
                    BasicTextField(
                        value = localQuery,
                        onValueChange = { localQuery = it },
                        singleLine = true,
                        textStyle = type.bodyCompact.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.accent),
                        decorationBox = { inner ->
                            if (localQuery.isEmpty()) {
                                Text("filter my list…", style = type.bodyCompact, color = colors.inkDim)
                            }
                            inner()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                ViewMode.entries.forEach { mode ->
                    TuiChip(
                        label = mode.label.take(3),
                        selected = viewMode == mode,
                        onClick = { viewMode = mode }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "SORT:", style = type.microLabel, color = colors.inkDim)
                ListSort.entries.forEach { s ->
                    TuiChip(label = s.label, selected = sortBy == s, onClick = { sortBy = s })
                }
                Text(text = "|", style = type.microLabel, color = colors.line)
                listOf("TV", "MOVIE", "OVA").forEach { f ->
                    TuiChip(
                        label = f,
                        selected = filterFormat == f,
                        onClick = { filterFormat = if (filterFormat == f) null else f }
                    )
                }
                Text(text = "|", style = type.microLabel, color = colors.line)
                TuiChip(label = "EXPORT JSON", onClick = onTriggerExportJson)
                TuiChip(label = "MAL XML", onClick = onTriggerExportXml)
                TuiChip(label = "IMPORT", onClick = onTriggerImportJson)
            }
        }

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                TuiAsciiEmpty(
                    title = "LIST IS EMPTY",
                    subtitle = "Add anime from Home, Find, or Calendar. Works 100% offline.",
                    actionLabel = "FIND ANIME",
                    onAction = { appViewModel.navigateToFindBrowse() }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (viewMode) {
                    ViewMode.GRID -> {
                        items(filtered.chunked(2)) { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { entry ->
                                    Box(modifier = Modifier.weight(1f)) {
                                        TuiAnimeGridCard(
                                            anime = entry.toSnapshotAnime(),
                                            libraryEntry = entry,
                                            onClick = { appViewModel.navigateToDetail(entry.source, entry.id) },
                                            onLongPress = { actionTarget = entry }
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    ViewMode.LIST -> {
                        items(filtered, key = { it.uid }) { entry ->
                            LibraryListItemRow(
                                entry = entry,
                                titleLang = settings.titleLanguage,
                                onOpen = { appViewModel.navigateToDetail(entry.source, entry.id) },
                                onIncrement = { appViewModel.incrementEpisode(entry.uid, 1) },
                                onMarkCompleted = {
                                    appViewModel.addOrUpdateStatus(entry.toSnapshotAnime(), LibraryStatus.COMPLETED)
                                },
                                onOpenActions = { actionTarget = entry }
                            )
                        }
                    }
                    ViewMode.TABLE -> {
                        items(filtered, key = { it.uid }) { entry ->
                            TuiAnimeTableRow(
                                anime = entry.toSnapshotAnime(),
                                libraryEntry = entry,
                                onClick = { appViewModel.navigateToDetail(entry.source, entry.id) },
                                onLongPress = { actionTarget = entry }
                            )
                        }
                    }
                }
            }
        }
    }

    actionTarget?.let { target ->
        LibraryActionSheet(
            entry = target,
            onSetStatus = { st -> appViewModel.addOrUpdateStatus(target.toSnapshotAnime(), st) },
            onSetScore = { score -> appViewModel.updateScore(target.uid, score) },
            onRemove = { appViewModel.removeFromLibrary(target.uid) },
            onOpenDetail = { appViewModel.navigateToDetail(target.source, target.id) },
            onDismiss = { actionTarget = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryListItemRow(
    entry: LibraryEntry,
    titleLang: com.example.data.model.TitleLanguage,
    onOpen: () -> Unit,
    onIncrement: () -> Unit,
    onMarkCompleted: () -> Unit,
    onOpenActions: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val title = entry.displayTitle(titleLang)
    var dragOffset by remember { mutableFloatStateOf(0f) }

    val totalStr = entry.totalEpisodes?.toString()?.padStart(2, '0') ?: "??"
    val curStr = entry.episodesWatched.toString().padStart(2, '0')
    val reachedTotal = entry.totalEpisodes != null &&
        entry.episodesWatched >= entry.totalEpisodes &&
        entry.status != LibraryStatus.COMPLETED

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .offset { IntOffset(dragOffset.roundToInt(), 0) }
            .background(colors.surface, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .pointerInput(entry.uid) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (dragOffset < -110f) onIncrement()
                        else if (dragOffset > 110f) onOpenActions()
                        dragOffset = 0f
                    },
                    onDragCancel = { dragOffset = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        dragOffset = (dragOffset + dragAmount).coerceIn(-160f, 160f)
                    }
                )
            }
            .combinedClickable(onClick = onOpen, onLongClick = onOpenActions)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TuiPosterImage(
                url = entry.posterSmall.ifBlank { entry.posterMedium.ifBlank { entry.posterLarge } },
                targetWidthDp = 48,
                isPinnedOffline = true,
                title = title,
                coverColorHex = entry.posterColor,
                modifier = Modifier.size(width = 48.dp, height = 68.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    style = type.bodyCompact,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${entry.status.shortLabel} // EP $curStr/$totalStr",
                        style = type.microLabel,
                        color = colors.inkDim
                    )
                    Text(
                        text = if (entry.userScore > 0) "★ ${entry.userScore}/10" else "★ —",
                        style = type.microLabel,
                        color = if (entry.userScore > 0) colors.accent else colors.inkDim
                    )
                }
                TuiSegBar(
                    value = entry.episodesWatched.toFloat(),
                    max = (entry.totalEpisodes ?: (entry.episodesWatched + 1).coerceAtLeast(12)).toFloat(),
                    segments = 14,
                    segmentHeight = 7.dp
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TuiBtn(
                    label = "+1",
                    onClick = onIncrement,
                    enabled = entry.totalEpisodes == null || entry.episodesWatched < entry.totalEpisodes,
                    variant = TuiBtnVariant.SOLID
                )
                TuiBtn(
                    label = "⋯",
                    onClick = onOpenActions,
                    variant = TuiBtnVariant.OUTLINE
                )
            }
        }

        if (reachedTotal) {
            TuiBtn(
                label = "MARK COMPLETED",
                onClick = onMarkCompleted,
                variant = TuiBtnVariant.ACCENT,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun LibraryActionSheet(
    entry: LibraryEntry,
    onSetStatus: (LibraryStatus) -> Unit,
    onSetScore: (Int) -> Unit,
    onRemove: () -> Unit,
    onOpenDetail: () -> Unit,
    onDismiss: () -> Unit
) {
    val type = TuiTheme.type
    val colors = TuiTheme.colors
    var score by remember { mutableIntStateOf(entry.userScore) }

    TuiBottomSheet(title = entry.displayTitle(TuiTheme.settings.titleLanguage), onDismiss = onDismiss) {
        Text(text = "STATUS", style = type.microLabel, color = colors.inkDim)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LibraryStatus.entries.forEach { st ->
                val active = entry.status == st
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (active) colors.ink else colors.bg, RoundedCornerShape(2.dp))
                        .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                        .clickable {
                            onSetStatus(st)
                            onDismiss()
                        }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = st.label,
                        style = type.microLabel,
                        color = if (active) colors.bg else colors.ink
                    )
                    if (active) Text(text = "●", style = type.microLabel, color = colors.accent)
                }
            }
        }

        TuiDottedDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = "MY SCORE", style = type.microLabel, color = colors.inkDim)
            Text(text = "$score / 10", style = type.microLabel, color = colors.accent)
        }
        TuiSegBar(
            value = score.toFloat(),
            max = 10f,
            segments = 10,
            segmentHeight = 16.dp,
            onSelectSegment = {
                score = it
                onSetScore(it)
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TuiBtn(
                label = "OPEN DETAIL",
                onClick = {
                    onDismiss()
                    onOpenDetail()
                },
                variant = TuiBtnVariant.OUTLINE,
                modifier = Modifier.weight(1f)
            )
            TuiBtn(
                label = "REMOVE",
                onClick = {
                    onRemove()
                    onDismiss()
                },
                variant = TuiBtnVariant.GHOST
            )
        }
    }
}
