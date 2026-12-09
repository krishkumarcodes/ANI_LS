package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AniLsApplication
import com.example.data.api.TerminalApiException
import com.example.data.model.Anime
import com.example.data.model.AnimeSource
import com.example.data.model.CrossSourceScores
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DetailUiState(
    val loading: Boolean = true,
    val isOfflineCached: Boolean = false,
    val error: String? = null,
    val anime: Anime? = null,
    val crossScores: CrossSourceScores = CrossSourceScores(loading = true)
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

    fun load(source: AnimeSource, id: String, forceRefresh: Boolean = false) {
        val key = "${source.name}:$id"
        if (!forceRefresh && loadedKey == key && _uiState.value.anime != null) return
        loadedKey = key

        val uid = "${source.name.lowercase()}:$id"
        viewModelScope.launch {
            libraryRepo.observeEntry(uid).collect { entry ->
                _libraryEntry.value = entry
            }
        }

        viewModelScope.launch {
            _uiState.value = DetailUiState(loading = true)
            try {
                val (anime, isCached) = animeRepo.getDetail(source, id, forceRefresh)
                _uiState.value = DetailUiState(
                    loading = false,
                    isOfflineCached = isCached,
                    error = if (isCached) "ERR NET // OFFLINE // SHOWING CACHED DETAIL" else null,
                    anime = anime,
                    crossScores = CrossSourceScores(loading = true)
                )
                // Lazily resolve cross-source scores
                val scores = animeRepo.getCrossSourceScores(anime)
                _uiState.value = _uiState.value.copy(crossScores = scores)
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
