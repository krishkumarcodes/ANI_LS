package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AniLsApplication
import com.example.data.api.TerminalApiException
import com.example.data.model.Anime
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimeSource
import com.example.data.model.SortOption
import com.example.data.model.ViewMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            _uiState.value = _uiState.value.copy(source = s.primarySource, viewMode = s.defaultViewMode)
            loadBrowseAndGenres(s.primarySource)
        }
    }

    fun setViewMode(mode: ViewMode) {
        _uiState.value = _uiState.value.copy(viewMode = mode)
        viewModelScope.launch { settingsRepo.updateDefaultViewMode(mode) }
    }

    fun switchSource(source: AnimeSource) {
        _uiState.value = _uiState.value.copy(source = source)
        if (_uiState.value.filter.isEmpty) {
            loadBrowseAndGenres(source)
        } else {
            executeSearch(page = 1, append = false)
        }
    }

    fun onQueryChange(newQuery: String) {
        val nextFilter = _uiState.value.filter.copy(query = newQuery)
        _uiState.value = _uiState.value.copy(filter = nextFilter)
        searchJob?.cancel()
        if (nextFilter.isEmpty) {
            _uiState.value = _uiState.value.copy(results = emptyList(), hasNextPage = false, error = null)
            return
        }
        searchJob = viewModelScope.launch {
            delay(400)
            if (newQuery.trim().length >= 2) {
                libraryRepo.saveRecentSearch(newQuery.trim())
            }
            executeSearch(page = 1, append = false)
        }
    }

    fun applyFilter(filter: AnimeFilter) {
        searchJob?.cancel()
        _uiState.value = _uiState.value.copy(filter = filter)
        if (filter.isEmpty) {
            _uiState.value = _uiState.value.copy(results = emptyList(), hasNextPage = false, error = null)
            loadBrowseAndGenres(_uiState.value.source)
        } else {
            if (filter.query.isNotBlank()) {
                viewModelScope.launch { libraryRepo.saveRecentSearch(filter.query.trim()) }
            }
            executeSearch(page = 1, append = false)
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
        executeSearch(page = cur.page + 1, append = true)
    }

    fun retry() {
        if (_uiState.value.filter.isEmpty) {
            loadBrowseAndGenres(_uiState.value.source)
        } else {
            executeSearch(page = 1, append = false)
        }
    }

    private fun loadBrowseAndGenres(source: AnimeSource) {
        viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            val (season, year) = HomeViewModel.currentSeasonAndYear()
            _uiState.value = _uiState.value.copy(loading = true, error = null)
            try {
                val genresDef = async { animeRepo.getGenres(source) }
                val trendDef = async {
                    animeRepo.browse(source, AnimeFilter(sort = SortOption.TRENDING), 1, s.showAdult, s.fallbackChain)
                }
                val seaDef = async {
                    animeRepo.getSeasonal(source, season, year, s.showAdult, s.fallbackChain)
                }
                val topDef = async {
                    animeRepo.browse(source, AnimeFilter(sort = SortOption.SCORE), 1, s.showAdult, s.fallbackChain)
                }
                val tr = trendDef.await()
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    actualSource = tr.actualSource,
                    isFallback = tr.isFallback,
                    isOfflineCached = tr.isCachedOffline,
                    genres = genresDef.await(),
                    browseTrending = tr.items.take(10),
                    browseSeasonal = seaDef.await().items.take(10),
                    browseTop = topDef.await().items.take(10)
                )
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

    private fun executeSearch(page: Int, append: Boolean) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            val cur = _uiState.value
            _uiState.value = cur.copy(
                loading = !append,
                loadingMore = append,
                error = null
            )
            try {
                val res = animeRepo.browse(
                    source = cur.source,
                    filter = cur.filter,
                    page = page,
                    showAdult = s.showAdult,
                    allowFallback = s.fallbackChain
                )
                val merged = if (append) (cur.results + res.items).distinctBy { it.uid } else res.items
                _uiState.value = _uiState.value.copy(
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
            } catch (e: TerminalApiException) {
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    loadingMore = false,
                    error = e.terminalMessage
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    loadingMore = false,
                    error = "ERR NET // ${e.message?.take(42) ?: "SEARCH FAILED"}"
                )
            }
        }
    }
}
