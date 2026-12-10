package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AniLsApplication
import com.example.data.api.RequestPriority
import com.example.data.api.TerminalApiException
import com.example.data.model.Anime
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimeSource
import com.example.data.model.SortOption
import com.example.data.model.ViewMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    val filter: AnimeFilter = AnimeFilter(),
    val viewMode: ViewMode = ViewMode.GRID,
    val results: List<Anime> = emptyList(),
    val page: Int = 1,
    val hasNextPage: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val minCharHint: Boolean = false,
    val error: String? = null,
    val browseTrending: List<Anime> = emptyList(),
    val browseSeasonal: List<Anime> = emptyList(),
    val browseTop: List<Anime> = emptyList(),
    val genres: List<String> = emptyList()
)

class FindViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AniLsApplication
    private val animeRepo = app.animeRepository
    private val libraryRepo = app.libraryRepository
    private val settingsRepo = app.settingsRepository

    val recentSearches: StateFlow<List<String>> = libraryRepo.recentSearchesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(FindUiState())
    val uiState: StateFlow<FindUiState> = _uiState.asStateFlow()

    private var debounceJob: Job? = null
    private var searchExecutionJob: Job? = null
    private var browseJob: Job? = null
    private val searchSeq = AtomicLong(0L)

    private data class FindPrefsKey(
        val source: AnimeSource,
        val showAdult: Boolean,
        val fallbackChain: Boolean,
        val defaultViewMode: ViewMode
    )

    init {
        viewModelScope.launch {
            settingsRepo.settingsFlow
                .map { FindPrefsKey(it.primarySource, it.showAdult, it.fallbackChain, it.defaultViewMode) }
                .distinctUntilChanged()
                .collect { prefs ->
                    val prev = _uiState.value
                    _uiState.value = prev.copy(
                        source = prefs.source,
                        viewMode = prefs.defaultViewMode
                    )
                    if (prev.filter.isEmpty) {
                        loadBrowseAndGenres(prefs.source)
                    } else {
                        executeSearch(page = 1, append = false, forceRefresh = false)
                    }
                }
        }
    }

    fun setViewMode(mode: ViewMode) {
        _uiState.value = _uiState.value.copy(viewMode = mode)
        viewModelScope.launch { settingsRepo.updateDefaultViewMode(mode) }
    }

    fun switchSource(source: AnimeSource) {
        viewModelScope.launch {
            animeRepo.resetSourceHealth(source)
            if (settingsRepo.settingsFlow.first().primarySource != source) {
                settingsRepo.updatePrimarySource(source)
            } else {
                _uiState.value = _uiState.value.copy(source = source)
                if (_uiState.value.filter.isEmpty) {
                    loadBrowseAndGenres(source)
                } else {
                    executeSearch(page = 1, append = false, forceRefresh = false)
                }
            }
        }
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
            if (_uiState.value.browseTrending.isEmpty()) {
                loadBrowseAndGenres(_uiState.value.source)
            }
            return
        }
        if (tooShort) {
            // Minimum 2 characters required for live query dispatch
            searchExecutionJob?.cancel()
            searchSeq.incrementAndGet()
            _uiState.value = _uiState.value.copy(loading = false, loadingMore = false)
            return
        }
        debounceJob = viewModelScope.launch {
            delay(400L)
            if (trimmed.length >= 2) {
                libraryRepo.saveRecentSearch(trimmed)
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
        val trimmed = targetFilter.query.trim()
        if (trimmed.length >= 2) {
            viewModelScope.launch { libraryRepo.saveRecentSearch(trimmed) }
        }
        executeSearch(page = 1, append = false, forceRefresh = false)
    }

    fun applyFilter(filter: AnimeFilter) {
        debounceJob?.cancel()
        _uiState.value = _uiState.value.copy(filter = filter, minCharHint = false, error = null)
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

    fun applySeasonPreset() {
        val (season, year) = HomeViewModel.currentSeasonAndYear()
        applyFilter(AnimeFilter(season = season, year = year, sort = SortOption.POPULARITY))
    }

    fun clearRecentSearches() {
        viewModelScope.launch { libraryRepo.clearRecentSearches() }
    }

    fun loadMore() {
        val cur = _uiState.value
        if (cur.loading || cur.loadingMore || !cur.hasNextPage) return
        executeSearch(page = cur.page + 1, append = true, forceRefresh = false)
    }

    fun retry() {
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
            val (season, year) = HomeViewModel.currentSeasonAndYear()
            _uiState.value = _uiState.value.copy(loading = true, error = null)
            try {
                // Reuses Home's shared cache key for trending + seasonal
                val genresDef = async { animeRepo.getGenres(source) }
                val trendDef = async {
                    animeRepo.browse(
                        source,
                        AnimeFilter(sort = SortOption.TRENDING),
                        page = 1,
                        showAdult = s.showAdult,
                        allowFallback = s.fallbackChain,
                        forceRefresh = forceRefresh,
                        priority = RequestPriority.USER
                    )
                }
                val seaDef = async {
                    animeRepo.getSeasonal(
                        source,
                        season,
                        year,
                        showAdult = s.showAdult,
                        allowFallback = s.fallbackChain,
                        forceRefresh = forceRefresh,
                        priority = RequestPriority.BACKGROUND
                    )
                }
                val topDef = async {
                    animeRepo.browse(
                        source,
                        AnimeFilter(sort = SortOption.SCORE),
                        page = 1,
                        showAdult = s.showAdult,
                        allowFallback = s.fallbackChain,
                        forceRefresh = forceRefresh,
                        priority = RequestPriority.BACKGROUND
                    )
                }
                val tr = trendDef.await()
                val sea = seaDef.await()
                val top = topDef.await()
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    actualSource = tr.actualSource,
                    isFallback = tr.isFallback,
                    isOfflineCached = tr.isCachedOffline,
                    genres = genresDef.await(),
                    browseTrending = tr.items.take(10),
                    browseSeasonal = sea.items.take(10),
                    browseTop = top.items.take(10)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: TerminalApiException) {
                _uiState.value = _uiState.value.copy(loading = false, error = e.terminalMessage)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    error = "ERR NET // ${e.message?.take(42) ?: "BROWSE FAILED"}"
                )
            }
        }
    }

    private fun executeSearch(page: Int, append: Boolean, forceRefresh: Boolean) {
        searchExecutionJob?.cancel()
        val mySeq = searchSeq.incrementAndGet()
        searchExecutionJob = viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            val cur = _uiState.value
            val snapshotSource = cur.source
            val snapshotFilter = cur.filter
            _uiState.value = cur.copy(
                loading = !append,
                loadingMore = append,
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
                // Ignore stale out-of-order response
                if (mySeq != searchSeq.get()) return@launch
                val latest = _uiState.value
                val merged = if (append) (latest.results + res.items).distinctBy { it.uid } else res.items
                _uiState.value = latest.copy(
                    loading = false,
                    loadingMore = false,
                    actualSource = res.actualSource,
                    isFallback = res.isFallback,
                    isOfflineCached = res.isCachedOffline,
                    results = merged,
                    page = page,
                    hasNextPage = res.hasNextPage,
                    error = if (res.isCachedOffline) "ERR NET // OFFLINE // SHOWING CACHED DATA" else null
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
                    error = "ERR NET // ${e.message?.take(42) ?: "SEARCH FAILED"}"
                )
            }
        }
    }
}
