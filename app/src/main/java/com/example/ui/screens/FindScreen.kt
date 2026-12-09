package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimeSource
import com.example.data.model.SortOption
import com.example.data.model.ViewMode
import com.example.ui.components.TuiAnimeGridCard
import com.example.ui.components.TuiAnimeListRow
import com.example.ui.components.TuiAnimeTableRow
import com.example.ui.components.TuiAsciiEmpty
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiErrorBanner
import com.example.ui.components.TuiPanel
import com.example.ui.components.TuiSegBar
import com.example.ui.components.TuiSkeletonBlock
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.AppViewModel
import com.example.ui.viewmodel.FindViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FindScreen(
    appViewModel: AppViewModel,
    initialQuery: String? = null,
    initialGenre: String? = null,
    initialSeasonPreset: Boolean = false,
    onConsumedPreset: () -> Unit = {},
    findViewModel: FindViewModel = viewModel()
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val state by findViewModel.uiState.collectAsStateWithLifecycle()
    val recentSearches by findViewModel.recentSearches.collectAsStateWithLifecycle()
    val libraryMap by appViewModel.libraryMap.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    var filterSheetOpen by remember { mutableStateOf(false) }

    LaunchedEffect(initialQuery, initialGenre, initialSeasonPreset) {
        if (!initialQuery.isNullOrBlank()) {
            findViewModel.submitSearch(initialQuery)
            onConsumedPreset()
        } else if (!initialGenre.isNullOrBlank()) {
            findViewModel.applyGenrePreset(initialGenre)
            onConsumedPreset()
        } else if (initialSeasonPreset) {
            findViewModel.applySeasonPreset()
            onConsumedPreset()
        }
    }

    val listState = rememberLazyListState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 4
        }
    }
    LaunchedEffect(shouldLoadMore, state.page, state.hasNextPage, state.loading, state.loadingMore) {
        if (shouldLoadMore && state.hasNextPage && !state.loading && !state.loadingMore && !state.filter.isEmpty) {
            findViewModel.loadMore()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Sticky Search & Controls Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .border(1.dp, colors.line)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bg, RoundedCornerShape(2.dp))
                    .border(1.dp, colors.ink, RoundedCornerShape(2.dp))
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(text = ">", style = type.body, color = colors.accent)
                BasicTextField(
                    value = state.filter.query,
                    onValueChange = { findViewModel.onQueryChange(it) },
                    singleLine = true,
                    textStyle = type.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            findViewModel.submitSearch()
                            focusManager.clearFocus()
                        }
                    ),
                    decorationBox = { inner ->
                        if (state.filter.query.isEmpty()) {
                            Text(
                                text = "search anime_",
                                style = type.body,
                                color = colors.inkDim
                            )
                        }
                        inner()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("find_search_input")
                )
                if (state.filter.query.isNotBlank()) {
                    Text(
                        text = "[GO]",
                        style = type.microLabel,
                        color = colors.accent,
                        modifier = Modifier
                            .clickable {
                                findViewModel.submitSearch()
                                focusManager.clearFocus()
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("find_search_submit")
                    )
                }
                if (state.filter.query.isNotEmpty()) {
                    Text(
                        text = "[✕]",
                        style = type.microLabel,
                        color = colors.inkDim,
                        modifier = Modifier
                            .clickable { findViewModel.onQueryChange("") }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("find_search_clear")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TuiBtn(
                        label = if (state.filter.activeCount > 0) "FILTERS (${state.filter.activeCount})" else "FILTERS",
                        onClick = { filterSheetOpen = true },
                        variant = if (state.filter.activeCount > 0) TuiBtnVariant.ACCENT else TuiBtnVariant.OUTLINE
                    )
                    AnimeSource.entries.forEach { src ->
                        TuiChip(
                            label = src.shortCode,
                            selected = state.source == src,
                            onClick = { findViewModel.switchSource(src) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ViewMode.entries.forEach { mode ->
                        TuiChip(
                            label = mode.label.take(3),
                            selected = state.viewMode == mode,
                            onClick = { findViewModel.setViewMode(mode) }
                        )
                    }
                }
            }

            if (recentSearches.isNotEmpty() && state.filter.isEmpty) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "RECENT:",
                        style = type.microLabel,
                        color = colors.inkDim
                    )
                    recentSearches.forEach { q ->
                        TuiChip(
                            label = q,
                            onClick = { findViewModel.submitSearch(q) }
                        )
                    }
                    Text(
                        text = "[CLEAR]",
                        style = type.microLabel,
                        color = colors.err,
                        modifier = Modifier.clickable { findViewModel.clearRecentSearches() }
                    )
                }
            }
        }

        // Content List
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.minCharHint) {
                item {
                    Text(
                        text = "> TYPE AT LEAST 2 CHARACTERS OR TAP [GO] TO SEARCH",
                        style = type.microLabel,
                        color = colors.accent
                    )
                }
            }

            if (state.isFallback) {
                item {
                    Text(
                        text = "SRC: ${state.actualSource.displayName} (FALLBACK)",
                        style = type.microLabel,
                        color = colors.warn
                    )
                }
            }

            if (state.error != null) {
                item {
                    TuiErrorBanner(
                        message = state.error!!,
                        onRetry = { findViewModel.retry() }
                    )
                }
            }

            if (state.filter.isEmpty) {
                // BROWSE MODE
                item {
                    TuiPanel(title = "TRENDING // ${state.actualSource.shortCode}") {
                        if (state.loading && state.browseTrending.isEmpty()) {
                            TuiSkeletonBlock(height = 160.dp)
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(state.browseTrending, key = { it.uid }) { anime ->
                                    Box(modifier = Modifier.width(134.dp)) {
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

                item {
                    TuiPanel(title = "SEASONAL") {
                        if (state.loading && state.browseSeasonal.isEmpty()) {
                            TuiSkeletonBlock(height = 160.dp)
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(state.browseSeasonal, key = { it.uid }) { anime ->
                                    Box(modifier = Modifier.width(134.dp)) {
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

                item {
                    TuiPanel(title = "TOP RATED") {
                        if (state.loading && state.browseTop.isEmpty()) {
                            TuiSkeletonBlock(height = 140.dp)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                state.browseTop.take(5).forEachIndexed { idx, anime ->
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

                item {
                    TuiPanel(title = "GENRES INDEX") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            state.genres.forEach { g ->
                                TuiChip(
                                    label = g,
                                    onClick = { findViewModel.applyGenrePreset(g) }
                                )
                            }
                        }
                    }
                }
            } else {
                // RESULTS MODE
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (state.loading) {
                                "QUERYING ${state.source.shortCode}…"
                            } else {
                                "RESULTS: ${state.results.size}${if (state.hasNextPage) "+" else ""} // SRC: ${state.actualSource.shortCode}"
                            },
                            style = type.microLabel,
                            color = colors.inkDim
                        )
                        Text(
                            text = "[ RESET ]",
                            style = type.microLabel,
                            color = colors.accent,
                            modifier = Modifier.clickable { findViewModel.applyFilter(AnimeFilter()) }
                        )
                    }
                }
                if (state.loading) {
                    items(4) { TuiSkeletonBlock(height = 96.dp) }
                } else if (state.results.isEmpty()) {
                    item {
                        TuiAsciiEmpty(
                            title = "NO MATCHING TITLES",
                            subtitle = "Adjust query, source, or active filters.",
                            actionLabel = "RESET FILTERS",
                            onAction = { findViewModel.applyFilter(AnimeFilter()) }
                        )
                    }
                } else {
                    when (state.viewMode) {
                        ViewMode.GRID -> {
                            val pairs = state.results.chunked(2)
                            items(pairs) { pair ->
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
                        ViewMode.LIST -> {
                            items(state.results, key = { it.uid }) { anime ->
                                TuiAnimeListRow(
                                    anime = anime,
                                    libraryEntry = libraryMap[anime.uid],
                                    onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                    onLongPress = { appViewModel.openQuickAdd(anime) }
                                )
                            }
                        }
                        ViewMode.TABLE -> {
                            items(state.results, key = { it.uid }) { anime ->
                                TuiAnimeTableRow(
                                    anime = anime,
                                    libraryEntry = libraryMap[anime.uid],
                                    onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                    onLongPress = { appViewModel.openQuickAdd(anime) }
                                )
                            }
                        }
                    }

                    if (state.hasNextPage) {
                        item {
                            TuiBtn(
                                label = if (state.loadingMore) "LOADING" else "LOAD MORE",
                                loading = state.loadingMore,
                                onClick = { findViewModel.loadMore() },
                                variant = TuiBtnVariant.OUTLINE,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }

    if (filterSheetOpen) {
        FindFilterSheet(
            currentFilter = state.filter,
            availableGenres = state.genres,
            onApply = {
                findViewModel.applyFilter(it)
                filterSheetOpen = false
            },
            onReset = {
                findViewModel.applyFilter(AnimeFilter(query = state.filter.query))
                filterSheetOpen = false
            },
            onDismiss = { filterSheetOpen = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FindFilterSheet(
    currentFilter: AnimeFilter,
    availableGenres: List<String>,
    onApply: (AnimeFilter) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val type = TuiTheme.type
    val colors = TuiTheme.colors
    var format by remember { mutableStateOf(currentFilter.format) }
    var status by remember { mutableStateOf(currentFilter.status) }
    var season by remember { mutableStateOf(currentFilter.season) }
    var year by remember { mutableStateOf(currentFilter.year) }
    var genres by remember { mutableStateOf(currentFilter.genres) }
    var sort by remember { mutableStateOf(currentFilter.sort) }
    var minScore by remember { mutableIntStateOf(currentFilter.minScore) }

    TuiBottomSheet(title = "SEARCH FILTERS", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(440.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(text = "SORT ORDER", style = type.microLabel, color = colors.inkDim)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SortOption.entries.forEach { s ->
                    TuiChip(label = s.label, selected = sort == s, onClick = { sort = s })
                }
            }

            Text(text = "FORMAT", style = type.microLabel, color = colors.inkDim)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("TV", "MOVIE", "OVA", "ONA", "SPECIAL").forEach { f ->
                    TuiChip(
                        label = f,
                        selected = format == f,
                        onClick = { format = if (format == f) null else f }
                    )
                }
            }

            Text(text = "STATUS", style = type.microLabel, color = colors.inkDim)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("AIRING", "FINISHED", "UPCOMING").forEach { st ->
                    TuiChip(
                        label = st,
                        selected = status == st,
                        onClick = { status = if (status == st) null else st }
                    )
                }
            }

            Text(text = "SEASON & YEAR", style = type.microLabel, color = colors.inkDim)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("WINTER", "SPRING", "SUMMER", "FALL").forEach { sea ->
                    TuiChip(
                        label = sea,
                        selected = season == sea,
                        onClick = { season = if (season == sea) null else sea }
                    )
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (2026 downTo 2015).forEach { y ->
                    TuiChip(
                        label = y.toString(),
                        selected = year == y,
                        onClick = { year = if (year == y) null else y }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "MIN SCORE", style = type.microLabel, color = colors.inkDim)
                Text(text = "$minScore / 10", style = type.microLabel, color = colors.accent)
            }
            TuiSegBar(
                value = minScore.toFloat(),
                max = 10f,
                segments = 10,
                segmentHeight = 16.dp,
                onSelectSegment = { seg ->
                    minScore = if (minScore == seg) 0 else seg
                }
            )

            Text(text = "GENRES", style = type.microLabel, color = colors.inkDim)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                availableGenres.forEach { g ->
                    val sel = g in genres
                    TuiChip(
                        label = g,
                        selected = sel,
                        onClick = {
                            genres = if (sel) genres - g else genres + g
                        }
                    )
                }
            }
        }

        TuiDottedDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TuiBtn(label = "RESET", onClick = onReset, variant = TuiBtnVariant.OUTLINE, modifier = Modifier.weight(1f))
            TuiBtn(
                label = "APPLY",
                onClick = {
                    onApply(
                        currentFilter.copy(
                            format = format,
                            status = status,
                            season = season,
                            year = year,
                            genres = genres,
                            sort = sort,
                            minScore = minScore
                        )
                    )
                },
                variant = TuiBtnVariant.ACCENT,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
