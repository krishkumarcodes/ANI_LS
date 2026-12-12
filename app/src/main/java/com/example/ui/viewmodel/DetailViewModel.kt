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
    val switchingSource: Boolean = false,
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
                    if (anime.scoreDistribution.isNotEmpty() || anime.statusDistribution.isNotEmpty()) add(DetailSection.STATS)
                    if (anime.themes != null) add(DetailSection.THEMES)
                }
                _uiState.value = DetailUiState(
                    loading = false,
                    isOfflineCached = isCached,
                    error = if (isCached) "ERR NET // OFFLINE // SHOWING CACHED DETAIL" else null,
                    anime = anime,
                    crossScores = CrossSourceScores(
                        anilistScore = if (anime.source == AnimeSource.ANILIST) anime.score else null,
                        malScore = if (anime.source == AnimeSource.JIKAN) anime.score else null,
                        kitsuScore = if (anime.source == AnimeSource.KITSU) anime.score else null,
                        shikimoriScore = if (anime.source == AnimeSource.SHIKIMORI) anime.score else null
                    ),
                    loadedSections = alreadyPopulated
                )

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

    fun switchDetailSource(
        targetSource: AnimeSource,
        onNotFound: (String) -> Unit,
        onResolved: (AnimeSource, String) -> Unit
    ) {
        val anime = _uiState.value.anime ?: return
        if (anime.source == targetSource) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(switchingSource = true)
            val resolved = animeRepo.resolveCrossSourceTarget(anime, targetSource)
            _uiState.value = _uiState.value.copy(switchingSource = false)
            if (resolved != null) {
                loadedKey = null
                onResolved(resolved.first, resolved.second)
            } else {
                onNotFound("NOT FOUND ON ${targetSource.displayName}")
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
                val latest = _uiState.value.anime ?: updated
                val merged = mergeSectionFields(latest, updated, section)
                _uiState.value = _uiState.value.copy(
                    anime = merged,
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

    internal fun mergeSectionFields(base: Anime, incoming: Anime, section: DetailSection): Anime {
        if (base.uid != incoming.uid) return base
        return when (section) {
            DetailSection.CHARACTERS -> base.copy(
                characters = incoming.characters.ifEmpty { base.characters },
                staff = incoming.staff.ifEmpty { base.staff }
            )
            DetailSection.RELATIONS_RECS -> base.copy(
                relations = incoming.relations.ifEmpty { base.relations },
                recommendations = incoming.recommendations.ifEmpty { base.recommendations }
            )
            DetailSection.EPISODES -> base.copy(
                episodeList = incoming.episodeList.ifEmpty { base.episodeList }
            )
            DetailSection.PICTURES -> base.copy(
                pictures = incoming.pictures.ifEmpty { base.pictures }
            )
            DetailSection.STATS -> base.copy(
                scoreDistribution = incoming.scoreDistribution.ifEmpty { base.scoreDistribution },
                statusDistribution = incoming.statusDistribution.ifEmpty { base.statusDistribution },
                rankings = incoming.rankings.ifEmpty { base.rankings }
            )
            DetailSection.THEMES -> base.copy(
                themes = incoming.themes ?: base.themes
            )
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

    fun markEpisodesUpTo(epNumber: Int) {
        val anime = _uiState.value.anime ?: return
        viewModelScope.launch {
            if (_libraryEntry.value == null) {
                libraryRepo.addOrUpdateStatus(anime, LibraryStatus.WATCHING)
            }
            libraryRepo.markEpisodesUpTo(anime.uid, epNumber)
        }
    }

    fun updateEntry(transform: (LibraryEntry) -> LibraryEntry, recordActivity: Boolean = false) {
        val current = _libraryEntry.value ?: return
        viewModelScope.launch {
            libraryRepo.upsertEntry(transform(current), recordWatchEvent = recordActivity)
        }
    }
}
