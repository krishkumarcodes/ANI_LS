package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import com.example.data.model.ViewMode
import com.example.ui.components.PixelIcon
import com.example.ui.components.PixelIconType
import com.example.ui.components.TuiAnimeGridCard
import com.example.ui.components.TuiAsciiEmpty
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiFormatters
import com.example.ui.components.TuiPosterImage
import com.example.ui.components.TuiSegBar
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.AppViewModel
import java.util.Locale
import kotlin.math.roundToInt

private enum class ListSort(val label: String) {
    UPDATED("UPDATED"),
    TITLE("TITLE"),
    SCORE("MY SCORE"),
    AVG("AVG SCORE"),
    PROGRESS("PROGRESS"),
    YEAR("YEAR")
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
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

    // 0 = ALL, 1..5 = LibraryStatus, 6 = FAVS
    var selectedTab by remember { mutableIntStateOf(0) }
    var localQuery by remember { mutableStateOf("") }
    var sortBy by remember { mutableStateOf(ListSort.UPDATED) }
    var sortAscending by remember { mutableStateOf(false) }
    var filterFormat by remember { mutableStateOf<String?>(null) }
    var filterGenre by remember { mutableStateOf<String?>(null) }
    var filterYear by remember { mutableStateOf<Int?>(null) }
    var viewMode by remember(settings.defaultViewMode) { mutableStateOf(settings.defaultViewMode) }
    var actionTarget by remember { mutableStateOf<LibraryEntry?>(null) }
    var sortSheetOpen by remember { mutableStateOf(false) }
    var filterSheetOpen by remember { mutableStateOf(false) }
    var overflowSheetOpen by remember { mutableStateOf(false) }
    var swipeHintDismissed by remember { mutableStateOf(false) }

    val statusStripState = rememberLazyListState()

    LaunchedEffect(initialStatusFilter) {
        if (initialStatusFilter != null) {
            selectedTab = LibraryStatus.entries.indexOf(initialStatusFilter) + 1
            onConsumedPreset()
        }
    }

    LaunchedEffect(selectedTab) {
        statusStripState.animateScrollToItem(selectedTab.coerceIn(0, 6))
    }

    val counts = remember(allEntries) {
        mapOf(
            0 to allEntries.size,
            1 to allEntries.count { it.status == LibraryStatus.WATCHING },
            2 to allEntries.count { it.status == LibraryStatus.COMPLETED },
            3 to allEntries.count { it.status == LibraryStatus.ON_HOLD },
            4 to allEntries.count { it.status == LibraryStatus.DROPPED },
            5 to allEntries.count { it.status == LibraryStatus.PLAN_TO_WATCH },
            6 to allEntries.count { it.isFavorite }
        )
    }

    val availableGenres = remember(allEntries) {
        allEntries.flatMap { it.genres }.distinct().sorted()
    }
    val availableYears = remember(allEntries) {
        allEntries.mapNotNull { it.year }.distinct().sortedDescending()
    }
    val localFilterCount = listOfNotNull(filterFormat, filterGenre, filterYear).size

    val filtered = remember(
        allEntries, selectedTab, localQuery, sortBy, sortAscending,
        filterFormat, filterGenre, filterYear, settings.titleLanguage
    ) {
        val statusTarget = if (selectedTab in 1..5) LibraryStatus.entries[selectedTab - 1] else null
        val favOnly = selectedTab == 6
        val q = localQuery.trim().lowercase()
        val comparator = when (sortBy) {
            ListSort.UPDATED -> compareBy<LibraryEntry> { it.updatedAt }
            ListSort.TITLE -> compareBy { it.displayTitle(settings.titleLanguage).lowercase() }
            ListSort.SCORE -> compareBy { it.userScore }
            ListSort.AVG -> compareBy { it.meanScore ?: 0.0 }
            ListSort.PROGRESS -> compareBy {
                val tot = it.totalEpisodes ?: 1
                it.episodesWatched.toFloat() / tot.coerceAtLeast(1)
            }
            ListSort.YEAR -> compareBy { it.year ?: 0 }
        }.let { base ->
            val defaultAsc = sortBy == ListSort.TITLE
            val useAsc = if (sortAscending) !defaultAsc else defaultAsc
            if (useAsc) base else base.reversed()
        }

        allEntries.asSequence()
            .filter { if (favOnly) it.isFavorite else (statusTarget == null || it.status == statusTarget) }
            .filter { filterFormat == null || it.format.equals(filterFormat, true) }
            .filter { filterGenre == null || it.genres.any { g -> g.equals(filterGenre, true) } }
            .filter { filterYear == null || it.year == filterYear }
            .filter {
                if (q.isEmpty()) true
                else (it.titleRomaji.orEmpty() + " " + it.titleEnglish.orEmpty() + " " + it.titleNative.orEmpty())
                    .lowercase().contains(q)
            }
            .sortedWith(comparator)
            .toList()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Horizontal Scrollable Status Strip with subtle fade edges
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .border(1.dp, colors.line)
        ) {
            val labels = listOf("ALL") + LibraryStatus.entries.map { it.shortLabel } + listOf("FAVS")
            LazyRow(
                state = statusStripState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(labels) { idx, lbl ->
                    val active = selectedTab == idx
                    val isFavTab = idx == 6
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 36.dp)
                            .background(if (active) colors.selBg else colors.bg, RoundedCornerShape(2.dp))
                            .border(1.dp, if (active) colors.selBg else colors.line, RoundedCornerShape(2.dp))
                            .clickable { selectedTab = idx }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (isFavTab) {
                            PixelIcon(
                                type = PixelIconType.HEART_FILLED,
                                tint = if (active) colors.selFg else colors.accentText,
                                size = 11.dp
                            )
                        }
                        Text(
                            text = "$lbl (${counts[idx] ?: 0})",
                            style = type.microLabel,
                            color = if (active) colors.selFg else colors.ink,
                            maxLines = 1
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(18.dp)
                    .fillMaxHeight(0.06f)
                    .background(Brush.horizontalGradient(listOf(Color.Transparent, colors.surface)))
            )
        }

        // 2-Row Toolbar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface2.copy(alpha = 0.4f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Row 1: Local filter + View modes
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(text = ">", style = type.microLabel, color = colors.accentText)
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
                    if (localQuery.isNotEmpty()) {
                        Text(
                            text = "[✕]",
                            style = type.microLabel,
                            color = colors.inkDim,
                            modifier = Modifier.clickable { localQuery = "" }
                        )
                    }
                }
                ViewMode.entries.forEach { mode ->
                    TuiChip(
                        label = mode.label,
                        selected = viewMode == mode,
                        minHeight = 36.dp,
                        onClick = { viewMode = mode }
                    )
                }
            }

            // Row 2: Sort sheet + Filter sheet + Overflow actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TuiBtn(
                    label = "SORT: ${sortBy.label} ▾",
                    onClick = { sortSheetOpen = true },
                    minHeight = 36.dp,
                    modifier = Modifier.weight(1f)
                )
                TuiBtn(
                    label = if (localFilterCount > 0) "FILTER · $localFilterCount" else "FILTER",
                    onClick = { filterSheetOpen = true },
                    minHeight = 36.dp,
                    variant = if (localFilterCount > 0) TuiBtnVariant.ACCENT else TuiBtnVariant.OUTLINE
                )
                TuiBtn(
                    label = "⋯",
                    onClick = { overflowSheetOpen = true },
                    minHeight = 36.dp,
                    contentDescription = "Library import export menu"
                )
            }
        }

        if (!swipeHintDismissed && filtered.isNotEmpty() && viewMode == ViewMode.LIST) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface2)
                    .border(1.dp, colors.line)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "← +1 EP · SWIPE ROW · STATUS →",
                    style = type.microLabel,
                    color = colors.inkDim
                )
                Text(
                    text = "[ ✕ ]",
                    style = type.microLabel,
                    color = colors.accentText,
                    modifier = Modifier.clickable { swipeHintDismissed = true }
                )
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
                                            showMyScoreInsteadOfPublic = true,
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
                        items(filtered.distinctBy { it.uid }, key = { it.uid }) { entry ->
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
                        stickyHeader {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.surface2)
                                    .border(1.dp, colors.line)
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TableHeaderCell("TITLE", sortBy == ListSort.TITLE, Modifier.weight(1f)) {
                                    if (sortBy == ListSort.TITLE) sortAscending = !sortAscending else {
                                        sortBy = ListSort.TITLE; sortAscending = false
                                    }
                                }
                                TableHeaderCell("FMT", false, Modifier.width(38.dp)) {}
                                TableHeaderCell("EP", sortBy == ListSort.PROGRESS, Modifier.width(46.dp)) {
                                    if (sortBy == ListSort.PROGRESS) sortAscending = !sortAscending else {
                                        sortBy = ListSort.PROGRESS; sortAscending = false
                                    }
                                }
                                TableHeaderCell("MY", sortBy == ListSort.SCORE, Modifier.width(30.dp)) {
                                    if (sortBy == ListSort.SCORE) sortAscending = !sortAscending else {
                                        sortBy = ListSort.SCORE; sortAscending = false
                                    }
                                }
                                TableHeaderCell("AVG", sortBy == ListSort.AVG, Modifier.width(34.dp)) {
                                    if (sortBy == ListSort.AVG) sortAscending = !sortAscending else {
                                        sortBy = ListSort.AVG; sortAscending = false
                                    }
                                }
                            }
                        }
                        items(filtered.distinctBy { it.uid }, key = { it.uid }) { entry ->
                            val title = entry.displayTitle(settings.titleLanguage)
                            val epCur = entry.episodesWatched.toString().padStart(2, '0')
                            val epTot = TuiFormatters.formatEpisodes(entry.totalEpisodes)
                            val myScore = if (entry.userScore > 0) "${entry.userScore}" else "—"
                            val avgScore = entry.meanScore?.let { String.format(Locale.US, "%.1f", it) } ?: "—"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.surface, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
                                    .combinedClickable(
                                        onClick = { appViewModel.navigateToDetail(entry.source, entry.id) },
                                        onLongClick = { actionTarget = entry }
                                    )
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = title,
                                    style = type.bodyCompact,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = TuiFormatters.formatMediaType(entry.format).take(4),
                                    style = type.microLabel,
                                    color = colors.inkDim,
                                    modifier = Modifier.width(38.dp)
                                )
                                Text(
                                    text = "$epCur/$epTot",
                                    style = type.microLabel,
                                    color = colors.ink,
                                    modifier = Modifier.width(46.dp)
                                )
                                Text(
                                    text = myScore,
                                    style = type.microLabel,
                                    color = if (entry.userScore > 0) colors.accentText else colors.inkDim,
                                    modifier = Modifier.width(30.dp)
                                )
                                Text(
                                    text = avgScore,
                                    style = type.microLabel,
                                    color = colors.inkDim,
                                    modifier = Modifier.width(34.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (sortSheetOpen) {
        TuiBottomSheet(title = "SORT MY LIST", onDismiss = { sortSheetOpen = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ListSort.entries.forEach { option ->
                    val active = sortBy == option
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (active) colors.selBg else colors.bg, RoundedCornerShape(2.dp))
                            .border(1.dp, if (active) colors.selBg else colors.line, RoundedCornerShape(2.dp))
                            .clickable {
                                sortBy = option
                                sortAscending = false
                                sortSheetOpen = false
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = option.label,
                            style = type.bodyCompact,
                            color = if (active) colors.selFg else colors.ink
                        )
                        if (active) Text("● ACTIVE", style = type.microLabel, color = colors.selSub)
                    }
                }
            }
        }
    }

    if (filterSheetOpen) {
        TuiBottomSheet(title = "FILTER MY LIST", onDismiss = { filterSheetOpen = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(text = "FORMAT", style = type.microLabel, color = colors.inkDim)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("TV", "MOVIE", "OVA", "ONA", "SPECIAL").forEach { f ->
                        TuiChip(
                            label = f,
                            selected = filterFormat == f,
                            onClick = { filterFormat = if (filterFormat == f) null else f }
                        )
                    }
                }

                if (availableGenres.isNotEmpty()) {
                    Text(text = "GENRE", style = type.microLabel, color = colors.inkDim)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        availableGenres.forEach { g ->
                            TuiChip(
                                label = g,
                                selected = filterGenre == g,
                                onClick = { filterGenre = if (filterGenre == g) null else g }
                            )
                        }
                    }
                }

                if (availableYears.isNotEmpty()) {
                    Text(text = "RELEASE YEAR", style = type.microLabel, color = colors.inkDim)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        availableYears.take(15).forEach { y ->
                            TuiChip(
                                label = y.toString(),
                                selected = filterYear == y,
                                onClick = { filterYear = if (filterYear == y) null else y }
                            )
                        }
                    }
                }
            }
            TuiDottedDivider()
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TuiBtn(
                    label = "RESET",
                    onClick = {
                        filterFormat = null
                        filterGenre = null
                        filterYear = null
                        filterSheetOpen = false
                    },
                    variant = TuiBtnVariant.OUTLINE,
                    modifier = Modifier.weight(1f)
                )
                TuiBtn(
                    label = "DONE",
                    onClick = { filterSheetOpen = false },
                    variant = TuiBtnVariant.ACCENT,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (overflowSheetOpen) {
        TuiBottomSheet(title = "LIBRARY BACKUP & TOOLS", onDismiss = { overflowSheetOpen = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TuiBtn(
                    label = "EXPORT LIBRARY JSON",
                    onClick = {
                        overflowSheetOpen = false
                        onTriggerExportJson()
                    },
                    variant = TuiBtnVariant.SOLID,
                    modifier = Modifier.fillMaxWidth()
                )
                TuiBtn(
                    label = "EXPORT MAL XML",
                    onClick = {
                        overflowSheetOpen = false
                        onTriggerExportXml()
                    },
                    variant = TuiBtnVariant.OUTLINE,
                    modifier = Modifier.fillMaxWidth()
                )
                TuiBtn(
                    label = "IMPORT JSON BACKUP",
                    onClick = {
                        overflowSheetOpen = false
                        onTriggerImportJson()
                    },
                    variant = TuiBtnVariant.OUTLINE,
                    modifier = Modifier.fillMaxWidth()
                )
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

@Composable
private fun TableHeaderCell(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    Text(
        text = if (active) "$label▾" else label,
        style = type.microLabel,
        color = if (active) colors.accentText else colors.inkDim,
        modifier = modifier.clickable(onClick = onClick),
        maxLines = 1
    )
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

    val totalStr = TuiFormatters.formatEpisodes(entry.totalEpisodes)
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
                isAdult = entry.genres.any { it.equals("Hentai", true) || it.equals("Erotica", true) },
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${entry.status.shortLabel} // EP $curStr/$totalStr",
                        style = type.microLabel,
                        color = colors.inkDim
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        PixelIcon(
                            type = PixelIconType.STAR,
                            tint = if (entry.userScore > 0) colors.accentText else colors.inkDim,
                            size = 10.dp
                        )
                        Text(
                            text = if (entry.userScore > 0) "MY ${entry.userScore}/10" else "UNRATED",
                            style = type.microLabel,
                            color = if (entry.userScore > 0) colors.accentText else colors.inkDim
                        )
                    }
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
                        .background(if (active) colors.selBg else colors.bg, RoundedCornerShape(2.dp))
                        .border(1.dp, if (active) colors.selBg else colors.line, RoundedCornerShape(2.dp))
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
                        color = if (active) colors.selFg else colors.ink
                    )
                    if (active) Text(text = "●", style = type.microLabel, color = colors.selSub)
                }
            }
        }

        TuiDottedDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = "MY SCORE", style = type.microLabel, color = colors.inkDim)
            Text(text = if (score > 0) "$score / 10" else "UNRATED", style = type.microLabel, color = colors.accentText)
        }
        TuiSegBar(
            value = score.toFloat(),
            max = 10f,
            segments = 10,
            segmentHeight = 16.dp,
            onSelectSegment = {
                val next = if (score == it) 0 else it
                score = next
                onSetScore(next)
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
