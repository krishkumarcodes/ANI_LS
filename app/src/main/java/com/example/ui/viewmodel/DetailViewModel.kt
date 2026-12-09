package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AniLsApplication
import com.example.data.api.RequestPriority
import com.example.data.api.TerminalApiException
import com.example.data.model.Anime
import com.example.data.model.AnimeSource
import com.example.data.model.CrossSourceScores
import com.example.data.model.DetailSection
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DetailUiState(
    val loading: Boolean = true,
    val isOfflineCached: Boolean = false,
    val error: String? = null,
    val anime: Anime? = null,
    val crossScores: CrossSourceScores = CrossSourceScores(),
    val loadingSections: Set<DetailSection> = emptySet(),
    val loadedSections: Set<DetailSection> = emptySet(),
    val sectionErrors: Map<DetailSection, String> = emptyMap()
)

class DetailViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AniLsApplication
    private val animeRepo = app.animeRepository
    private val libraryRepo = app.libraryRepository

    private val _uiState = MutableStateFlow(DetailUiState())
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    private val _libraryEntry = MutableStateFlow<LibraryEntry?>(null)
    val libraryEntry: StateFlow<LibraryEntry?> = _libraryEntry.asStateFlow()

    private var loadedKey: String? = null
    private var entryCollectJob: Job? = null
    private var detailLoadJob: Job? = null

    fun load(source: AnimeSource, id: String, forceRefresh: Boolean = false) {
        val key = "${source.name}:$id"
        if (!forceRefresh && loadedKey == key && _uiState.value.anime != null) return
        loadedKey = key

        val uid = "${source.name.lowercase()}:$id"
        entryCollectJob?.cancel()
        entryCollectJob = viewModelScope.launch {
            libraryRepo.observeEntry(uid).collect { entry ->
                _libraryEntry.value = entry
            }
        }

        detailLoadJob?.cancel()
        detailLoadJob = viewModelScope.launch {
            _uiState.value = DetailUiState(loading = true)
            try {
                // Core detail only on open: synopsis, stats, trailer, specs, genres (zero sub-section burst)
                val (anime, isCached) = animeRepo.getDetailCore(
                    source = source,
                    id = id,
                    forceRefresh = forceRefresh,
                    priority = RequestPriority.USER
                )
                val alreadyPopulated = buildSet {
                    if (anime.characters.isNotEmpty()) add(DetailSection.CHARACTERS)
                    if (anime.relations.isNotEmpty() || anime.recommendations.isNotEmpty()) add(DetailSection.RELATIONS_RECS)
                    if (anime.episodeList.isNotEmpty()) add(DetailSection.EPISODES)
                    if (anime.pictures.isNotEmpty()) add(DetailSection.PICTURES)
                }
                _uiState.value = DetailUiState(
                    loading = false,
                    isOfflineCached = isCached,
                    error = if (isCached) "ERR NET // OFFLINE // SHOWING CACHED DETAIL" else null,
                    anime = anime,
                    crossScores = CrossSourceScores(
                        anilistScore = if (anime.source == AnimeSource.ANILIST) anime.score else null,
                        malScore = if (anime.source == AnimeSource.JIKAN) anime.score else null,
                        kitsuScore = if (anime.source == AnimeSource.KITSU) anime.score else null
                    ),
                    loadedSections = alreadyPopulated
                )

                // Keep library metadata snapshot fresh if older than 7 days
                val libEntry = _libraryEntry.value
                if (libEntry != null && System.currentTimeMillis() - libEntry.updatedAt > 7L * 86400_000L) {
                    libraryRepo.upsertEntry(
                        libEntry.copy(
                            titleRomaji = anime.title.romaji ?: libEntry.titleRomaji,
                            titleEnglish = anime.title.english ?: libEntry.titleEnglish,
                            titleNative = anime.title.native ?: libEntry.titleNative,
                            totalEpisodes = anime.episodes ?: libEntry.totalEpisodes,
                            meanScore = anime.score ?: libEntry.meanScore
                        ),
                        recordWatchEvent = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: TerminalApiException) {
                _uiState.value = DetailUiState(loading = false, error = e.terminalMessage)
            } catch (e: Exception) {
                _uiState.value = DetailUiState(
                    loading = false,
                    error = "ERR NET // ${e.message?.take(42) ?: "DETAIL FAILED"}"
                )
            }
        }
    }

    fun loadCrossSourceScores(forceRefresh: Boolean = false) {
        val anime = _uiState.value.anime ?: return
        val curScores = _uiState.value.crossScores
        if (!forceRefresh && (curScores.loading || curScores.requested)) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                crossScores = curScores.copy(loading = true, requested = true)
            )
            try {
                val scores = animeRepo.getCrossSourceScores(anime, forceRefresh = forceRefresh)
                _uiState.value = _uiState.value.copy(crossScores = scores)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.value = _uiState.value.copy(
                    crossScores = _uiState.value.crossScores.copy(loading = false, requested = true)
                )
            }
        }
    }

    fun loadSection(section: DetailSection, force: Boolean = false) {
        val cur = _uiState.value
        val anime = cur.anime ?: return
        if (!force && (section in cur.loadingSections || section in cur.loadedSections)) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                loadingSections = _uiState.value.loadingSections + section,
                sectionErrors = _uiState.value.sectionErrors - section
            )
            try {
                val updated = animeRepo.loadDetailSection(anime, section)
                _uiState.value = _uiState.value.copy(
                    anime = updated,
                    loadingSections = _uiState.value.loadingSections - section,
                    loadedSections = _uiState.value.loadedSections + section
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    loadingSections = _uiState.value.loadingSections - section,
                    sectionErrors = _uiState.value.sectionErrors + (section to (e.message ?: "LOAD FAILED"))
                )
            }
        }
    }

    fun toggleEpisodeWatched(epNumber: Int) {
        val anime = _uiState.value.anime ?: return
        viewModelScope.launch {
            if (_libraryEntry.value == null) {
                libraryRepo.addOrUpdateStatus(anime, LibraryStatus.WATCHING)
            }
            libraryRepo.toggleEpisodeChecked(anime.uid, epNumber)
        }
    }

    fun updateEntry(transform: (LibraryEntry) -> LibraryEntry, recordActivity: Boolean = false) {
        val current = _libraryEntry.value ?: return
        viewModelScope.launch {
            libraryRepo.upsertEntry(transform(current), recordWatchEvent = recordActivity)
        }
    }
}
