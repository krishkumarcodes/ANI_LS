package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.Anime
import com.example.data.model.AnimeSource
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import com.example.ui.components.TuiAnimeGridCard
import com.example.ui.components.TuiAnimeListRow
import com.example.ui.components.TuiAsciiEmpty
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiErrorBanner
import com.example.ui.components.TuiPanel
import com.example.ui.components.TuiPosterImage
import com.example.ui.components.TuiSegBar
import com.example.ui.components.TuiSkeletonBlock
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.AppViewModel
import com.example.ui.viewmodel.HomeViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    appViewModel: AppViewModel,
    homeViewModel: HomeViewModel = viewModel()
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    val state by homeViewModel.uiState.collectAsStateWithLifecycle()
    val libraryEntries by appViewModel.libraryEntries.collectAsStateWithLifecycle()
    val libraryMap by appViewModel.libraryMap.collectAsStateWithLifecycle()

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            nowMs = System.currentTimeMillis()
            while (true) {
                delay(30_000L)
                nowMs = System.currentTimeMillis()
            }
        }
    }

    val weekdayStr = remember(nowMs) {
        SimpleDateFormat("EEEE", Locale.US).format(Date(nowMs)).uppercase()
    }
    val subDateStr = remember(nowMs) {
        SimpleDateFormat("dd.MM.yy HH.mm", Locale.US).format(Date(nowMs))
    }

    val watchingList = remember(libraryEntries) {
        libraryEntries.filter { it.status == LibraryStatus.WATCHING }
    }
    val completedCount = remember(libraryEntries) {
        libraryEntries.count { it.status == LibraryStatus.COMPLETED }
    }
    val meanScoreStr = remember(libraryEntries) {
        val scored = libraryEntries.filter { it.userScore > 0 }
        if (scored.isEmpty()) "—"
        else String.format(Locale.US, "%.1f", scored.map { it.userScore }.average())
    }

    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = { homeViewModel.refresh() },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Big Doto weekday heading + date + inline source switcher
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = weekdayStr,
                            style = type.display,
                            color = colors.ink,
                            maxLines = 1
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = subDateStr,
                            style = type.bodyCompact,
                            color = colors.inkDim
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            AnimeSource.entries.forEach { src ->
                                TuiChip(
                                    label = src.shortCode,
                                    selected = state.activeSource == src,
                                    onClick = { homeViewModel.switchSource(src) }
                                )
                            }
                        }
                    }
                    if (state.isFallback) {
                        Text(
                            text = "SRC: ${state.actualSource.displayName} (FALLBACK)",
                            style = type.microLabel,
                            color = colors.warn
                        )
                    }
                    if (state.refreshing) {
                        Text(
                            text = "[ REFRESHING ▖ ]",
                            style = type.microLabel,
                            color = colors.accent
                        )
                    }
                }
            }

            if (state.error != null) {
                item {
                    TuiErrorBanner(
                        message = state.error!!,
                        onRetry = { homeViewModel.refresh() }
                    )
                }
            }

            // Stats Strip (3 KV cells)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface, RoundedCornerShape(2.dp))
                        .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatStripCell("WATCHING", watchingList.size.toString().padStart(2, '0'), Modifier.weight(1f))
                    StatStripCell("COMPLETED", completedCount.toString().padStart(2, '0'), Modifier.weight(1f))
                    StatStripCell("MEAN SCORE", meanScoreStr, Modifier.weight(1f))
                }
            }

            // 1. CONTINUE WATCHING
            item {
                TuiPanel(
                    title = "CONTINUE WATCHING (${watchingList.size})",
                    collapsible = true,
                    heroBrackets = true
                ) {
                    if (watchingList.isEmpty()) {
                        TuiAsciiEmpty(
                            title = "NOTHING IN WATCHING",
                            subtitle = "Start tracking an anime to log episodes here.",
                            actionLabel = "BROWSE ANIME",
                            onAction = { appViewModel.navigateToFindBrowse() }
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(watchingList, key = { it.uid }) { entry ->
                                ContinueWatchingCard(
                                    entry = entry,
                                    titleLang = settings.titleLanguage,
                                    onOpen = { appViewModel.navigateToDetail(entry.source, entry.id) },
                                    onIncrement = { appViewModel.incrementEpisode(entry.uid, 1) }
                                )
                            }
                        }
                    }
                }
            }

            // 2. AIRING TODAY
            item {
                TuiPanel(
                    title = "AIRING TODAY (${state.airingToday.size})",
                    collapsible = true
                ) {
                    if (state.loading && state.airingToday.isEmpty()) {
                        TuiSkeletonBlock(height = 68.dp)
                    } else if (state.airingToday.isEmpty()) {
                        Text(
                            text = "NO UPCOMING EPISODES SCHEDULED TODAY.",
                            style = type.microLabel,
                            color = colors.inkDim
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.airingToday.forEach { item ->
                                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault())
                                    .format(Date(item.airingAtSeconds * 1000L))
                                val diffSec = item.airingAtSeconds - (nowMs / 1000L)
                                val countdown = if (diffSec > 0) {
                                    val hrs = diffSec / 3600
                                    val mins = (diffSec % 3600) / 60
                                    "NEXT EP IN ${hrs.toString().padStart(2, '0')}h ${mins.toString().padStart(2, '0')}m"
                                } else {
                                    "AIRED TODAY"
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(colors.bg, RoundedCornerShape(2.dp))
                                        .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                        .clickable {
                                            appViewModel.navigateToDetail(item.anime.source, item.anime.id)
                                        }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = timeStr,
                                        style = type.h2,
                                        color = colors.accent
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.anime.title.preferred(settings.titleLanguage),
                                            style = type.bodyCompact,
                                            color = colors.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "EP ${item.episode.toString().padStart(2, '0')} // $countdown",
                                            style = type.microLabel,
                                            color = colors.inkDim
                                        )
                                    }
                                    val inLib = libraryMap.containsKey(item.anime.uid)
                                    TuiBtn(
                                        label = if (inLib) "✓" else "+",
                                        onClick = { appViewModel.openQuickAdd(item.anime) },
                                        variant = if (inLib) TuiBtnVariant.SOLID else TuiBtnVariant.OUTLINE
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. TRENDING NOW
            item {
                TuiPanel(title = "TRENDING NOW", collapsible = true) {
                    if (state.loading && state.trending.isEmpty()) {
                        TuiSkeletonBlock(height = 170.dp)
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(state.trending, key = { it.uid }) { anime ->
                                Box(modifier = Modifier.width(136.dp)) {
                                    TuiAnimeGridCard(
                                        anime = anime,
                                        libraryEntry = libraryMap[anime.uid],
                                        onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                        onLongPress = { appViewModel.openQuickAdd(anime) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. THIS SEASON (2 cols, 6 items)
            item {
                TuiPanel(
                    title = "THIS SEASON // ${state.seasonLabel}",
                    collapsible = true,
                    trailingHeader = {
                        Text(
                            text = "[ VIEW ALL ]",
                            style = type.microLabel,
                            color = colors.accent,
                            modifier = Modifier.clickable { appViewModel.navigateToFindSeasonal() }
                        )
                    }
                ) {
                    if (state.loading && state.seasonal.isEmpty()) {
                        TuiSkeletonBlock(height = 180.dp)
                    } else {
                        val rows = state.seasonal.chunked(2)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            rows.forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pair.forEach { anime ->
                                        Box(modifier = Modifier.weight(1f)) {
                                            TuiAnimeGridCard(
                                                anime = anime,
                                                libraryEntry = libraryMap[anime.uid],
                                                onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                                onLongPress = { appViewModel.openQuickAdd(anime) }
                                            )
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // 5. TOP RATED
            item {
                TuiPanel(title = "TOP RATED", collapsible = true) {
                    if (state.loading && state.topRated.isEmpty()) {
                        TuiSkeletonBlock(height = 140.dp)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.topRated.forEachIndexed { idx, anime ->
                                TuiAnimeListRow(
                                    anime = anime,
                                    libraryEntry = libraryMap[anime.uid],
                                    rankIndex = idx + 1,
                                    onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                    onLongPress = { appViewModel.openQuickAdd(anime) }
                                )
                            }
                        }
                    }
                }
            }

            // 6. MOST POPULAR
            item {
                TuiPanel(title = "MOST POPULAR", collapsible = true) {
                    if (state.loading && state.mostPopular.isEmpty()) {
                        TuiSkeletonBlock(height = 140.dp)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.mostPopular.forEachIndexed { idx, anime ->
                                TuiAnimeListRow(
                                    anime = anime,
                                    libraryEntry = libraryMap[anime.uid],
                                    rankIndex = idx + 1,
                                    onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                    onLongPress = { appViewModel.openQuickAdd(anime) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatStripCell(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(text = label, style = type.microLabel, color = colors.inkDim)
        Text(text = value, style = type.h1, color = colors.ink)
    }
}

@Composable
private fun ContinueWatchingCard(
    entry: LibraryEntry,
    titleLang: com.example.data.model.TitleLanguage,
    onOpen: () -> Unit,
    onIncrement: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val title = entry.displayTitle(titleLang)
    val totalStr = entry.totalEpisodes?.toString()?.padStart(2, '0') ?: "??"
    val curStr = entry.episodesWatched.toString().padStart(2, '0')

    Row(
        modifier = Modifier
            .width(248.dp)
            .background(colors.bg, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .clickable(onClick = onOpen)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TuiPosterImage(
            url = entry.posterSmall.ifBlank { entry.posterMedium.ifBlank { entry.posterLarge } },
            targetWidthDp = 52,
            isPinnedOffline = true,
            title = title,
            coverColorHex = entry.posterColor,
            modifier = Modifier.size(width = 52.dp, height = 74.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = title,
                style = type.bodyCompact,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "EP $curStr/$totalStr",
                style = type.microLabel,
                color = colors.accent
            )
            TuiSegBar(
                value = entry.episodesWatched.toFloat(),
                max = (entry.totalEpisodes ?: (entry.episodesWatched + 1).coerceAtLeast(12)).toFloat(),
                segments = 12,
                segmentHeight = 7.dp
            )
            TuiBtn(
                label = "+1 EP",
                onClick = onIncrement,
                enabled = entry.totalEpisodes == null || entry.episodesWatched < entry.totalEpisodes,
                variant = TuiBtnVariant.SOLID,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
