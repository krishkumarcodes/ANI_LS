package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.ui.components.TuiErrorBanner
import com.example.ui.components.TuiPanel
import com.example.ui.components.TuiPosterImage
import com.example.ui.components.TuiSkeletonBlock
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.AppViewModel
import com.example.ui.viewmodel.FindViewModel
import java.util.Locale

private val POPULAR_SEARCHES = listOf("Frieren", "Dandadan", "Chainsaw Man", "Steins;Gate", "Cyberpunk")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FindScreen(
    appViewModel: AppViewModel,
    initialQuery: String? = null,
    initialGenre: String? = null,
    initialStudio: String? = null,
    initialSeasonPreset: Boolean = false,
    onConsumedPreset: () -> Unit = {},
    findViewModel: FindViewModel = viewModel()
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    val state by findViewModel.uiState.collectAsStateWithLifecycle()
    val recentSearches by findViewModel.recentSearches.collectAsStateWithLifecycle()
    val filterPresets by findViewModel.filterPresets.collectAsStateWithLifecycle()
    val libraryMap by appViewModel.libraryMap.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    var filterSheetOpen by remember { mutableStateOf(false) }
    var sortSheetOpen by remember { mutableStateOf(false) }
    var adultConfirmOpen by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }

    val screenshotPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                findViewModel.identifyScreenshot(bytes, mime)
            } else {
                appViewModel.showToast("ERR // COULD NOT READ SCREENSHOT")
            }
        }
    }

    LaunchedEffect(initialQuery, initialGenre, initialStudio, initialSeasonPreset) {
        if (!initialQuery.isNullOrBlank()) {
            findViewModel.submitSearch(initialQuery)
            onConsumedPreset()
        } else if (!initialGenre.isNullOrBlank()) {
            findViewModel.applyGenrePreset(initialGenre)
            onConsumedPreset()
        } else if (!initialStudio.isNullOrBlank()) {
            findViewModel.applyStudioPreset(initialStudio)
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

    val activeChips = remember(state.filter) { buildActiveFilterTokens(state.filter) }

    Column(modifier = Modifier.fillMaxSize()) {
        // 2-Row Sticky Search & Controls Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .border(1.dp, colors.line)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Row 1: Search bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bg, RoundedCornerShape(2.dp))
                    .border(1.dp, colors.ink, RoundedCornerShape(2.dp))
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(text = ">", style = type.body, color = colors.accentText)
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
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (state.filter.query.isEmpty()) {
                                Text(text = "search anime_", style = type.body, color = colors.inkDim)
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { searchFocused = it.isFocused }
                        .testTag("find_search_input")
                )
                if (state.filter.query.isNotBlank()) {
                    Text(
                        text = "[GO]",
                        style = type.microLabel,
                        color = colors.accentText,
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

            // Row 2: Filters + Sort dropdown + View modes (+ 2|3 cols when GRID)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TuiBtn(
                    label = if (state.filter.activeCount > 0) "FILTERS · ${state.filter.activeCount}" else "FILTERS",
                    onClick = {
                        findViewModel.ensureCatalogLoaded()
                        filterSheetOpen = true
                    },
                    minHeight = 36.dp,
                    variant = if (state.filter.activeCount > 0) TuiBtnVariant.ACCENT else TuiBtnVariant.OUTLINE
                )
                TuiBtn(
                    label = "SORT: ${state.filter.sort.label} ▾",
                    onClick = { sortSheetOpen = true },
                    minHeight = 36.dp,
                    variant = TuiBtnVariant.OUTLINE
                )
                TuiBtn(
                    label = "SCREENSHOT",
                    onClick = {
                        screenshotPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    minHeight = 36.dp,
                    variant = TuiBtnVariant.OUTLINE,
                    modifier = Modifier.testTag("find_screenshot_btn")
                )
                ViewMode.entries.forEach { mode ->
                    TuiChip(
                        label = mode.label,
                        selected = state.viewMode == mode,
                        minHeight = 36.dp,
                        onClick = { findViewModel.setViewMode(mode) }
                    )
                }
                if (state.viewMode == ViewMode.GRID) {
                    TuiChip(
                        label = "2C",
                        selected = state.gridColumns == 2,
                        minHeight = 36.dp,
                        onClick = { findViewModel.setGridColumns(2) }
                    )
                    TuiChip(
                        label = "3C",
                        selected = state.gridColumns == 3,
                        minHeight = 36.dp,
                        onClick = { findViewModel.setGridColumns(3) }
                    )
                }
            }

            // Recent + Popular search chips when input empty & focused or in browse mode
            if ((searchFocused || state.filter.isEmpty) && state.filter.query.isEmpty()) {
                if (recentSearches.isNotEmpty() || searchFocused) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (recentSearches.isNotEmpty()) {
                            Text(text = "RECENT:", style = type.microLabel, color = colors.inkDim)
                            recentSearches.take(10).forEach { q ->
                                TuiChip(
                                    label = q,
                                    minHeight = 30.dp,
                                    onClick = {
                                        findViewModel.submitSearch(q)
                                        focusManager.clearFocus()
                                    }
                                )
                            }
                            Text(
                                text = "[CLEAR]",
                                style = type.microLabel,
                                color = colors.err,
                                modifier = Modifier.clickable { findViewModel.clearRecentSearches() }
                            )
                        }
                        if (searchFocused) {
                            Text(text = "POP:", style = type.microLabel, color = colors.inkDim)
                            POPULAR_SEARCHES.forEach { p ->
                                TuiChip(
                                    label = p,
                                    minHeight = 30.dp,
                                    onClick = {
                                        findViewModel.submitSearch(p)
                                        focusManager.clearFocus()
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Active filter chips bar
            if (activeChips.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    activeChips.forEach { (label, clearedFilter) ->
                        TuiChip(
                            label = "$label ✕",
                            selected = true,
                            minHeight = 30.dp,
                            onClick = { findViewModel.applyFilter(clearedFilter) }
                        )
                    }
                    Text(
                        text = "[ RESET ]",
                        style = type.microLabel,
                        color = colors.accentText,
                        modifier = Modifier
                            .clickable { findViewModel.applyFilter(AnimeFilter(query = state.filter.query)) }
                            .padding(horizontal = 4.dp)
                    )
                }
            }
        }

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
                        color = colors.accentText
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

            if (state.actualSource == AnimeSource.KITSU && (state.filter.excludedGenres.isNotEmpty() || state.filter.excludedTags.isNotEmpty())) {
                item {
                    Text(
                        text = "NOTE: EXCLUDE FILTERED ON DEVICE FOR KITSU",
                        style = type.microLabel,
                        color = colors.warn
                    )
                }
            }

            if (state.error != null) {
                item {
                    TuiErrorBanner(
                        message = state.error!!,
                        onRetry = { findViewModel.retry() },
                        onSwitchSource = { findViewModel.tryAnotherSource() }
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
                                items(state.browseTrending.distinctBy { it.uid }, key = { it.uid }) { anime ->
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
                        if ((state.loading || state.browseSeasonalLoading) && state.browseSeasonal.isEmpty()) {
                            TuiSkeletonBlock(height = 160.dp)
                        } else if (state.browseSeasonal.isEmpty()) {
                            Text(
                                text = "SEASONAL FEED UNAVAILABLE RIGHT NOW.",
                                style = type.microLabel,
                                color = colors.inkDim
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(state.browseSeasonal.distinctBy { it.uid }, key = { it.uid }) { anime ->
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
                        if ((state.loading || state.browseTopLoading) && state.browseTop.isEmpty()) {
                            TuiSkeletonBlock(height = 140.dp)
                        } else if (state.browseTop.isEmpty()) {
                            Text(
                                text = "TOP RATED FEED UNAVAILABLE RIGHT NOW.",
                                style = type.microLabel,
                                color = colors.inkDim
                            )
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
                    TuiPanel(title = "GENRE & CATEGORY INDEX (BROWSE)") {
                        val browseTiles = remember(state.genres, state.filterCatalog, state.showAdult) {
                            val topGenres = state.genres
                            val topThemes = state.filterCatalog
                                .filter { it.category in setOf("DEMOGRAPHICS", "THEMES") }
                                .filter { state.showAdult || !it.isAdult }
                                .map { it.name }
                                .take(10)
                            (topGenres + topThemes).distinct()
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            browseTiles.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    pair.forEach { g ->
                                        val isThemeTag = state.filterCatalog.firstOrNull { it.name.equals(g, true) }
                                            ?.category in setOf("THEMES", "DEMOGRAPHICS", "SETTING", "TECHNICAL")
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .background(colors.bg, RoundedCornerShape(2.dp))
                                                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                                .clickable {
                                                    if (isThemeTag) {
                                                        findViewModel.applyFilter(AnimeFilter(tags = listOf(g), sort = SortOption.POPULARITY))
                                                    } else {
                                                        findViewModel.applyGenrePreset(g)
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = g.uppercase(),
                                                style = type.microLabel,
                                                color = colors.ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(text = "→", style = type.microLabel, color = colors.accentText)
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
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
                            color = colors.accentText,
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
                            val cols = state.gridColumns.coerceIn(2, 3)
                            val rows = state.results.chunked(cols)
                            items(rows) { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { anime ->
                                        Box(modifier = Modifier.weight(1f)) {
                                            TuiAnimeGridCard(
                                                anime = anime,
                                                libraryEntry = libraryMap[anime.uid],
                                                compactColumns = cols,
                                                onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                                onLongPress = { appViewModel.openQuickAdd(anime) }
                                            )
                                        }
                                    }
                                    repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                        ViewMode.LIST -> {
                            items(state.results.distinctBy { it.uid }, key = { it.uid }) { anime ->
                                TuiAnimeListRow(
                                    anime = anime,
                                    libraryEntry = libraryMap[anime.uid],
                                    onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                    onLongPress = { appViewModel.openQuickAdd(anime) }
                                )
                            }
                        }
                        ViewMode.TABLE -> {
                            items(state.results.distinctBy { it.uid }, key = { it.uid }) { anime ->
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

    if (sortSheetOpen) {
        TuiBottomSheet(title = "SORT RESULTS", onDismiss = { sortSheetOpen = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SortOption.entries.forEach { option ->
                    val active = state.filter.sort == option
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (active) colors.selBg else colors.bg, RoundedCornerShape(2.dp))
                            .border(1.dp, if (active) colors.selBg else colors.line, RoundedCornerShape(2.dp))
                            .clickable {
                                findViewModel.updateSort(option)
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
        FindFilterSheet(
            currentFilter = state.filter,
            availableGenres = state.genres,
            filterCatalog = state.filterCatalog,
            presets = filterPresets,
            globalShowAdult = settings.showAdult,
            previewCount = state.previewCount,
            previewLoading = state.previewLoading,
            onDraftChange = { findViewModel.requestFilterPreview(it) },
            onRequestEnableAdult = { adultConfirmOpen = true },
            onDisableAdult = { appViewModel.setShowAdult(false) },
            onSavePreset = { name, f ->
                findViewModel.saveFilterPreset(name, f)
                appViewModel.showToast("SAVED PRESET: ${name.uppercase()}")
            },
            onDeletePreset = { findViewModel.deleteFilterPreset(it) },
            onApply = {
                findViewModel.applyFilter(it)
                filterSheetOpen = false
            },
            onReset = {
                findViewModel.applyFilter(AnimeFilter(query = state.filter.query))
                filterSheetOpen = false
            },
            onDismiss = { filterSheetOpen = false },
            activeSource = state.actualSource
        )
    }

    if (adultConfirmOpen) {
        TuiBottomSheet(title = "CONFIRM 18+ CONTENT", onDismiss = { adultConfirmOpen = false }) {
            Text(
                text = "I AM 18 OR OLDER — Enable adult/18+ titles, explicit tags, and MATURE (18+) categories in search and browse results?",
                style = type.body,
                color = colors.ink
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TuiBtn(label = "CANCEL", onClick = { adultConfirmOpen = false }, modifier = Modifier.weight(1f))
                TuiBtn(
                    label = "CONFIRM",
                    onClick = {
                        appViewModel.setShowAdult(true)
                        adultConfirmOpen = false
                    },
                    variant = TuiBtnVariant.ACCENT,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (state.traceMoeOpen) {
        TuiBottomSheet(
            title = "IDENTIFY SCREENSHOT // TRACE.MOE",
            onDismiss = { findViewModel.closeTraceMoeSheet() }
        ) {
            when {
                state.traceMoeLoading -> {
                    TuiSkeletonBlock(height = 84.dp)
                    Text(
                        text = "SCANNING FRAME VIA TRACE.MOE…",
                        style = type.microLabel,
                        color = colors.inkDim
                    )
                }
                state.traceMoeError != null -> {
                    TuiErrorBanner(
                        message = state.traceMoeError!!,
                        onRetry = null
                    )
                }
                state.traceMoeMatches.isEmpty() -> {
                    TuiAsciiEmpty(
                        title = "NO MATCH FOUND",
                        subtitle = "Try another uncropped anime screenshot."
                    )
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.traceMoeMatches.forEach { m ->
                            val pct = (m.similarity * 100.0).toInt().coerceIn(0, 100)
                            val secTotal = m.fromSeconds.toInt().coerceAtLeast(0)
                            val ts = "${(secTotal / 60).toString().padStart(2, '0')}:${(secTotal % 60).toString().padStart(2, '0')}"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .clickable {
                                        findViewModel.closeTraceMoeSheet()
                                        appViewModel.navigateToDetail(AnimeSource.ANILIST, m.anilistId.toString())
                                    }
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TuiPosterImage(
                                    url = m.previewImageUrl,
                                    title = m.title,
                                    targetWidthDp = 64,
                                    isAdult = m.isAdult,
                                    modifier = Modifier.size(width = 64.dp, height = 46.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = m.title,
                                        style = type.bodyCompact,
                                        color = colors.ink,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$pct% MATCH · EP ${m.episode ?: "?"} @ $ts",
                                        style = type.microLabel,
                                        color = colors.accentText
                                    )
                                }
                                Text(
                                    text = "OPEN →",
                                    style = type.microLabel,
                                    color = colors.ink
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildActiveFilterTokens(filter: AnimeFilter): List<Pair<String, AnimeFilter>> {
    val list = mutableListOf<Pair<String, AnimeFilter>>()
    filter.format?.let { list += "FMT: $it" to filter.copy(format = null) }
    filter.status?.let { list += "ST: $it" to filter.copy(status = null) }
    filter.season?.let { list += "SEA: $it" to filter.copy(season = null) }
    filter.year?.let { list += "YR: $it" to filter.copy(year = null) }
    if (filter.yearFrom != null || filter.yearTo != null) {
        list += "YR: ${filter.yearFrom ?: "…"}–${filter.yearTo ?: "…"}" to filter.copy(yearFrom = null, yearTo = null)
    }
    filter.studio?.let { list += "STUDIO: $it" to filter.copy(studio = null) }
    if (filter.minScoreTenths > 0) {
        list += "SCORE ≥ ${String.format(Locale.US, "%.1f", filter.minScoreTenths / 10.0)}" to filter.copy(minScoreTenths = 0)
    }
    filter.genres.forEach { g -> list += "+$g" to filter.copy(genres = filter.genres - g) }
    filter.excludedGenres.forEach { g -> list += "−$g" to filter.copy(excludedGenres = filter.excludedGenres - g) }
    filter.tags.forEach { t -> list += "#+$t" to filter.copy(tags = filter.tags - t) }
    filter.excludedTags.forEach { t -> list += "#−$t" to filter.copy(excludedTags = filter.excludedTags - t) }
    return list
}
