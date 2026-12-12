package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AniLsApplication
import com.example.data.api.NetworkMonitor
import com.example.data.api.RequestPriority
import com.example.data.api.TerminalApiException
import com.example.data.model.Anime
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimeSource
import com.example.data.model.FilterCatalogItem
import com.example.data.model.FilterPreset
import com.example.data.model.SortOption
import com.example.data.model.TraceMoeMatch
import com.example.data.model.ViewMode
import com.example.data.repository.StaticFilterCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

data class FindUiState(
    val source: AnimeSource = AnimeSource.ANILIST,
    val actualSource: AnimeSource = AnimeSource.ANILIST,
    val isFallback: Boolean = false,
    val isOfflineCached: Boolean = false,
    val showAdult: Boolean = false,
    val filter: AnimeFilter = AnimeFilter(),
    val viewMode: ViewMode = ViewMode.GRID,
    val gridColumns: Int = 2,
    val results: List<Anime> = emptyList(),
    val page: Int = 1,
    val hasNextPage: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val minCharHint: Boolean = false,
    val error: String? = null,
    val browseTrending: List<Anime> = emptyList(),
    val browseSeasonal: List<Anime> = emptyList(),
    val browseSeasonalLoading: Boolean = false,
    val browseTop: List<Anime> = emptyList(),
    val browseTopLoading: Boolean = false,
    val genres: List<String> = emptyList(),
    val filterCatalog: List<FilterCatalogItem> = emptyList(),
    val previewCount: Int? = null,
    val previewLoading: Boolean = false,
    val traceMoeOpen: Boolean = false,
    val traceMoeLoading: Boolean = false,
    val traceMoeError: String? = null,
    val traceMoeMatches: List<TraceMoeMatch> = emptyList()
)

class FindViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AniLsApplication
    private val animeRepo = app.animeRepository
    private val libraryRepo = app.libraryRepository
    private val settingsRepo = app.settingsRepository

    val recentSearches: StateFlow<List<String>> = libraryRepo.recentSearchesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filterPresets: StateFlow<List<FilterPreset>> = settingsRepo.filterPresetsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(FindUiState())
    val uiState: StateFlow<FindUiState> = _uiState.asStateFlow()

    private var debounceJob: Job? = null
    private var previewJob: Job? = null
    private var searchExecutionJob: Job? = null
    private var browseJob: Job? = null
    private var catalogJob: Job? = null
    private val searchSeq = AtomicLong(0L)
    private var restoredLastFilter = false

    private data class FindPrefsKey(
        val source: AnimeSource,
        val showAdult: Boolean,
        val fallbackChain: Boolean,
        val enabledProviders: Map<AnimeSource, Boolean>,
        val providerOrder: List<AnimeSource>,
        val customBaseUrls: Map<AnimeSource, String>,
        val recoverRev: Long
    )

    init {
        viewModelScope.launch {
            settingsRepo.settingsFlow
                .map { it.defaultViewMode to it.findGridColumns }
                .distinctUntilChanged()
                .collect { (mode, cols) ->
                    _uiState.value = _uiState.value.copy(
                        viewMode = mode,
                        gridColumns = cols.coerceIn(2, 3)
                    )
                }
        }

        viewModelScope.launch {
            val savedFilter = runCatching { settingsRepo.lastFilterFlow.first() }.getOrNull()
            if (savedFilter != null && !restoredLastFilter && !savedFilter.isEmpty && _uiState.value.filter.isEmpty) {
                restoredLastFilter = true
                _uiState.value = _uiState.value.copy(filter = savedFilter)
            }
            combine(settingsRepo.settingsFlow, animeRepo.recoverRevision) { it, rev ->
                FindPrefsKey(
                    it.primarySource,
                    it.showAdult,
                    it.fallbackChain,
                    it.enabledProviders,
                    it.providerOrder,
                    it.customBaseUrls,
                    rev
                )
            }
                .distinctUntilChanged()
                .collect { prefs ->
                    val prev = _uiState.value
                    val cleanFilter = if (!prefs.showAdult) {
                        prev.filter.copy(
                            genres = prev.filter.genres.filterNot { StaticFilterCatalog.isExplicitName(it) },
                            excludedGenres = prev.filter.excludedGenres.filterNot { StaticFilterCatalog.isExplicitName(it) },
                            tags = prev.filter.tags.filterNot { StaticFilterCatalog.isExplicitName(it) },
                            excludedTags = prev.filter.excludedTags.filterNot { StaticFilterCatalog.isExplicitName(it) }
                        )
                    } else prev.filter

                    _uiState.value = prev.copy(
                        source = prefs.source,
                        showAdult = prefs.showAdult,
                        filter = cleanFilter
                    )
                    if (cleanFilter.isEmpty) {
                        loadBrowseAndGenres(prefs.source, forceRefresh = prefs.recoverRev > 0)
                    } else {
                        executeSearch(page = 1, append = false, forceRefresh = prefs.recoverRev > 0)
                        loadCatalogOnly(prefs.source, prefs.showAdult)
                    }
                }
        }
    }

    fun setViewMode(mode: ViewMode) {
        _uiState.value = _uiState.value.copy(viewMode = mode)
        viewModelScope.launch { settingsRepo.updateDefaultViewMode(mode) }
    }

    fun setGridColumns(cols: Int) {
        val c = cols.coerceIn(2, 3)
        _uiState.value = _uiState.value.copy(gridColumns = c)
        viewModelScope.launch { settingsRepo.updateFindGridColumns(c) }
    }

    fun updateSort(sort: SortOption) {
        applyFilter(_uiState.value.filter.copy(sort = sort))
    }

    fun onQueryChange(newQuery: String) {
        val nextFilter = _uiState.value.filter.copy(query = newQuery)
        val trimmed = newQuery.trim()
        val tooShort = trimmed.length == 1 && nextFilter.activeCount == 0
        _uiState.value = _uiState.value.copy(
            filter = nextFilter,
            minCharHint = tooShort,
            error = null
        )
        debounceJob?.cancel()
        if (nextFilter.isEmpty) {
            searchExecutionJob?.cancel()
            searchSeq.incrementAndGet()
            _uiState.value = _uiState.value.copy(
                results = emptyList(),
                hasNextPage = false,
                loading = false,
                loadingMore = false,
                minCharHint = false,
                error = null
            )
            viewModelScope.launch { settingsRepo.saveLastFilter(AnimeFilter()) }
            if (_uiState.value.browseTrending.isEmpty()) {
                loadBrowseAndGenres(_uiState.value.source)
            }
            return
        }
        if (tooShort) {
            searchExecutionJob?.cancel()
            searchSeq.incrementAndGet()
            _uiState.value = _uiState.value.copy(loading = false, loadingMore = false)
            return
        }
        debounceJob = viewModelScope.launch {
            delay(400L)
            if (trimmed.length >= 2) {
                viewModelScope.launch { libraryRepo.saveRecentSearch(trimmed) }
            }
            executeSearch(page = 1, append = false, forceRefresh = false)
        }
    }

    fun submitSearch(explicitQuery: String? = null) {
        debounceJob?.cancel()
        val targetFilter = if (explicitQuery != null) {
            _uiState.value.filter.copy(query = explicitQuery)
        } else {
            _uiState.value.filter
        }
        _uiState.value = _uiState.value.copy(filter = targetFilter, minCharHint = false, error = null)
        viewModelScope.launch { settingsRepo.saveLastFilter(targetFilter) }
        if (targetFilter.isEmpty) {
            searchExecutionJob?.cancel()
            searchSeq.incrementAndGet()
            _uiState.value = _uiState.value.copy(
                results = emptyList(),
                hasNextPage = false,
                loading = false,
                loadingMore = false,
                error = null
            )
            loadBrowseAndGenres(_uiState.value.source)
            return
        }
        browseJob?.cancel()
        val trimmed = targetFilter.query.trim()
        if (trimmed.length >= 2) {
            viewModelScope.launch { libraryRepo.saveRecentSearch(trimmed) }
        }
        executeSearch(page = 1, append = false, forceRefresh = false)
    }

    fun applyFilter(filter: AnimeFilter) {
        debounceJob?.cancel()
        _uiState.value = _uiState.value.copy(filter = filter, minCharHint = false, error = null)
        viewModelScope.launch { settingsRepo.saveLastFilter(filter) }
        if (filter.isEmpty) {
            searchExecutionJob?.cancel()
            searchSeq.incrementAndGet()
            _uiState.value = _uiState.value.copy(
                results = emptyList(),
                hasNextPage = false,
                loading = false,
                loadingMore = false,
                error = null
            )
            loadBrowseAndGenres(_uiState.value.source)
        } else {
            browseJob?.cancel()
            val trimmed = filter.query.trim()
            if (trimmed.length >= 2) {
                viewModelScope.launch { libraryRepo.saveRecentSearch(trimmed) }
            }
            executeSearch(page = 1, append = false, forceRefresh = false)
        }
    }

    fun applyGenrePreset(genre: String) {
        applyFilter(AnimeFilter(genres = listOf(genre), sort = SortOption.POPULARITY))
    }

    fun applyStudioPreset(studio: String) {
        applyFilter(AnimeFilter(studio = studio, sort = SortOption.POPULARITY))
    }

    fun applySeasonPreset() {
        val (season, year) = HomeViewModel.currentSeasonAndYear()
        applyFilter(AnimeFilter(season = season, year = year, sort = SortOption.POPULARITY))
    }

    fun requestFilterPreview(draftFilter: AnimeFilter) {
        previewJob?.cancel()
        if (draftFilter.isEmpty) {
            _uiState.value = _uiState.value.copy(previewCount = null, previewLoading = false)
            return
        }
        previewJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(previewLoading = true)
            delay(500L)
            val s = settingsRepo.settingsFlow.first()
            val count = animeRepo.previewFilterCount(s.primarySource, draftFilter, s.showAdult)
            _uiState.value = _uiState.value.copy(previewCount = count, previewLoading = false)
        }
    }

    fun ensureCatalogLoaded() {
        viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            loadCatalogOnly(s.primarySource, s.showAdult)
        }
    }

    private fun seedStaticCatalogIfNeeded(showAdult: Boolean) {
        if (_uiState.value.filterCatalog.isEmpty() || _uiState.value.genres.isEmpty()) {
            val staticItems = StaticFilterCatalog.buildStaticItems(showAdult)
            val staticGenres = staticItems.filter { it.category == "GENRES" }.map { it.name }
            _uiState.value = _uiState.value.copy(
                filterCatalog = _uiState.value.filterCatalog.ifEmpty { staticItems },
                genres = _uiState.value.genres.ifEmpty { staticGenres }
            )
        }
    }

    private fun loadCatalogOnly(source: AnimeSource, showAdult: Boolean) {
        seedStaticCatalogIfNeeded(showAdult)
        catalogJob?.cancel()
        catalogJob = viewModelScope.launch {
            val catalog = animeRepo.getFilterCatalog(source, showAdult)
            val genres = catalog.filter { it.category == "GENRES" }
                .map { it.name }
                .ifEmpty { StaticFilterCatalog.buildStaticItems(showAdult).filter { it.category == "GENRES" }.map { it.name } }
            _uiState.value = _uiState.value.copy(filterCatalog = catalog, genres = genres)
        }
    }

    fun saveFilterPreset(name: String, filter: AnimeFilter) {
        val cleanName = name.trim().take(24)
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            val current = filterPresets.value.toMutableList()
            current.removeAll { it.name.equals(cleanName, ignoreCase = true) }
            current.add(0, FilterPreset(cleanName, filter))
            settingsRepo.saveFilterPresets(current.take(10))
        }
    }

    fun deleteFilterPreset(name: String) {
        viewModelScope.launch {
            val updated = filterPresets.value.filterNot { it.name == name }
            settingsRepo.saveFilterPresets(updated)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch { libraryRepo.clearRecentSearches() }
    }

    fun identifyScreenshot(imageBytes: ByteArray, mimeType: String = "image/jpeg") {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                traceMoeOpen = true,
                traceMoeLoading = true,
                traceMoeError = null,
                traceMoeMatches = emptyList()
            )
            try {
                val s = settingsRepo.settingsFlow.first()
                val matches = animeRepo.identifyScreenshot(imageBytes, mimeType, s.showAdult)
                _uiState.value = _uiState.value.copy(
                    traceMoeLoading = false,
                    traceMoeMatches = matches,
                    traceMoeError = if (matches.isEmpty()) "NO MATCHING ANIME FRAME FOUND" else null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: TerminalApiException) {
                _uiState.value = _uiState.value.copy(traceMoeLoading = false, traceMoeError = e.terminalMessage)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    traceMoeLoading = false,
                    traceMoeError = "ERR TM // ${e.message?.take(48) ?: "UPLOAD FAILED"}"
                )
            }
        }
    }

    fun closeTraceMoeSheet() {
        _uiState.value = _uiState.value.copy(traceMoeOpen = false)
    }

    fun tryAnotherSource() {
        viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            val candidates = s.orderedEnabledSources(s.primarySource)
            val next = candidates.firstOrNull { it != _uiState.value.actualSource }
                ?: candidates.firstOrNull { it != s.primarySource }
                ?: candidates.first()
            animeRepo.resetSourceHealth(next)
            settingsRepo.updatePrimarySource(next)
        }
    }

    fun loadMore() {
        val cur = _uiState.value
        if (cur.loading || cur.loadingMore || !cur.hasNextPage) return
        executeSearch(page = cur.page + 1, append = true, forceRefresh = false)
    }

    fun retry() {
        NetworkMonitor.reprobe(app)
        if (_uiState.value.filter.isEmpty) {
            loadBrowseAndGenres(_uiState.value.source, forceRefresh = true)
        } else {
            executeSearch(page = 1, append = false, forceRefresh = true)
        }
    }

    private fun loadBrowseAndGenres(source: AnimeSource, forceRefresh: Boolean = false) {
        browseJob?.cancel()
        browseJob = viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            animeRepo.updateSettingsSnapshot(s)
            seedStaticCatalogIfNeeded(s.showAdult)
            loadCatalogOnly(source, s.showAdult)
            val (season, year) = HomeViewModel.currentSeasonAndYear()
            _uiState.value = _uiState.value.copy(
                loading = true,
                browseSeasonalLoading = true,
                browseTopLoading = true,
                error = null
            )
            try {
                val tr = animeRepo.browse(
                    source,
                    AnimeFilter(sort = SortOption.TRENDING),
                    page = 1,
                    showAdult = s.showAdult,
                    allowFallback = s.fallbackChain,
                    forceRefresh = forceRefresh,
                    priority = RequestPriority.USER
                )
                if (!_uiState.value.filter.isEmpty) return@launch
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    actualSource = tr.actualSource,
                    isFallback = tr.isFallback,
                    isOfflineCached = tr.isCachedOffline,
                    browseTrending = tr.items.distinctBy { it.uid }.take(10)
                )

                launch {
                    delay(140L)
                    val sea = runCatching {
                        animeRepo.getSeasonal(
                            source,
                            season,
                            year,
                            showAdult = s.showAdult,
                            allowFallback = s.fallbackChain,
                            forceRefresh = forceRefresh,
                            priority = RequestPriority.BACKGROUND
                        )
                    }.getOrNull()
                    if (!_uiState.value.filter.isEmpty) return@launch
                    _uiState.value = _uiState.value.copy(
                        browseSeasonalLoading = false,
                        browseSeasonal = sea?.items?.distinctBy { it.uid }?.take(10) ?: _uiState.value.browseSeasonal
                    )
                }

                launch {
                    delay(280L)
                    val top = runCatching {
                        animeRepo.browse(
                            source,
                            AnimeFilter(sort = SortOption.SCORE),
                            page = 1,
                            showAdult = s.showAdult,
                            allowFallback = s.fallbackChain,
                            forceRefresh = forceRefresh,
                            priority = RequestPriority.BACKGROUND
                        )
                    }.getOrNull()
                    if (!_uiState.value.filter.isEmpty) return@launch
                    _uiState.value = _uiState.value.copy(
                        browseTopLoading = false,
                        browseTop = top?.items?.distinctBy { it.uid }?.take(10) ?: _uiState.value.browseTop
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: TerminalApiException) {
                if (!_uiState.value.filter.isEmpty) return@launch
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    browseSeasonalLoading = false,
                    browseTopLoading = false,
                    error = e.terminalMessage
                )
            } catch (e: Exception) {
                if (!_uiState.value.filter.isEmpty) return@launch
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    browseSeasonalLoading = false,
                    browseTopLoading = false,
                    error = "ERR NET // ${e.message?.take(60) ?: "BROWSE FAILED"}"
                )
            }
        }
    }

    private fun executeSearch(page: Int, append: Boolean, forceRefresh: Boolean) {
        browseJob?.cancel()
        searchExecutionJob?.cancel()
        val mySeq = searchSeq.incrementAndGet()
        searchExecutionJob = viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            animeRepo.updateSettingsSnapshot(s)
            val cur = _uiState.value
            val snapshotSource = cur.source
            val snapshotFilter = cur.filter
            _uiState.value = cur.copy(
                loading = !append,
                loadingMore = append,
                browseSeasonalLoading = false,
                browseTopLoading = false,
                error = null
            )
            try {
                val res = animeRepo.browse(
                    source = snapshotSource,
                    filter = snapshotFilter,
                    page = page,
                    showAdult = s.showAdult,
                    allowFallback = s.fallbackChain,
                    forceRefresh = forceRefresh,
                    priority = RequestPriority.USER
                )
                if (mySeq != searchSeq.get()) return@launch
                val latest = _uiState.value
                val safeItems = if (s.showAdult) res.items else res.items.filterNot { it.resolvedIsAdult }
                val merged = if (append) (latest.results + safeItems).distinctBy { it.uid } else safeItems.distinctBy { it.uid }
                _uiState.value = latest.copy(
                    loading = false,
                    loadingMore = false,
                    actualSource = res.actualSource,
                    isFallback = res.isFallback,
                    isOfflineCached = res.isCachedOffline,
                    results = merged,
                    page = page,
                    hasNextPage = res.hasNextPage,
                    error = if (res.isCachedOffline) "ERR NET // SHOWING CACHED DATA" else null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: TerminalApiException) {
                if (mySeq != searchSeq.get()) return@launch
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    loadingMore = false,
                    error = e.terminalMessage
                )
            } catch (e: Exception) {
                if (mySeq != searchSeq.get()) return@launch
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    loadingMore = false,
                    error = "ERR NET // ${e.message?.take(60) ?: "SEARCH FAILED"}"
                )
            }
        }
    }
}
