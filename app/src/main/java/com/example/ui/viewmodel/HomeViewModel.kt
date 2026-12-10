package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AniLsApplication
import com.example.data.api.NetworkMonitor
import com.example.data.api.RequestPriority
import com.example.data.api.TerminalApiException
import com.example.data.model.AiringScheduleItem
import com.example.data.model.Anime
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimeSource
import com.example.data.model.SortOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Calendar

data class HomeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val activeSource: AnimeSource = AnimeSource.ANILIST,
    val actualSource: AnimeSource = AnimeSource.ANILIST,
    val isFallback: Boolean = false,
    val isOfflineCached: Boolean = false,
    val error: String? = null,
    val seasonLabel: String = "",
    val trending: List<Anime> = emptyList(),
    val seasonal: List<Anime> = emptyList(),
    val topRated: List<Anime> = emptyList(),
    val mostPopular: List<Anime> = emptyList(),
    val airingToday: List<AiringScheduleItem> = emptyList()
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AniLsApplication
    private val animeRepo = app.animeRepository
    private val settingsRepo = app.settingsRepository

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    private data class HomePrefsKey(
        val source: AnimeSource,
        val showAdult: Boolean,
        val fallbackChain: Boolean
    )

    init {
        viewModelScope.launch {
            settingsRepo.settingsFlow
                .map { HomePrefsKey(it.primarySource, it.showAdult, it.fallbackChain) }
                .distinctUntilChanged()
                .collect { prefs ->
                    loadHome(sourceOverride = prefs.source, forceRefresh = false)
                }
        }
    }

    fun switchSource(source: AnimeSource) {
        viewModelScope.launch {
            animeRepo.resetSourceHealth(source)
            if (settingsRepo.settingsFlow.first().primarySource != source) {
                settingsRepo.updatePrimarySource(source)
            } else {
                loadHome(sourceOverride = source, forceRefresh = false)
            }
        }
    }

    fun refresh() {
        loadHome(sourceOverride = _uiState.value.activeSource, forceRefresh = true)
    }

    fun loadHome(sourceOverride: AnimeSource? = null, forceRefresh: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val settings = settingsRepo.settingsFlow.first()
            val src = sourceOverride ?: settings.primarySource
            val (season, year) = currentSeasonAndYear()
            val sourceChanged = _uiState.value.activeSource != src
            _uiState.value = _uiState.value.copy(
                loading = (!forceRefresh && _uiState.value.trending.isEmpty()) || sourceChanged,
                refreshing = forceRefresh,
                activeSource = src,
                seasonLabel = "$season $year",
                error = null
            )

            try {
                val calStart = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis / 1000L
                val calEnd = calStart + 86400L
                val weekdayName = when (Calendar.getInstance().get(Calendar.DAY_OF_WEEK)) {
                    Calendar.MONDAY -> "monday"
                    Calendar.TUESDAY -> "tuesday"
                    Calendar.WEDNESDAY -> "wednesday"
                    Calendar.THURSDAY -> "thursday"
                    Calendar.FRIDAY -> "friday"
                    Calendar.SATURDAY -> "saturday"
                    else -> "sunday"
                }

                // Wave 1 (Above-the-fold priority): Airing Today + Trending
                val trendingDef = async {
                    animeRepo.browse(
                        src,
                        AnimeFilter(sort = SortOption.TRENDING),
                        page = 1,
                        showAdult = settings.showAdult,
                        allowFallback = settings.fallbackChain,
                        forceRefresh = forceRefresh,
                        priority = RequestPriority.USER
                    )
                }
                val schedDef = async {
                    try {
                        animeRepo.getWeeklySchedule(
                            src,
                            calStart,
                            calEnd,
                            weekdayName,
                            allowFallback = settings.fallbackChain,
                            forceRefresh = forceRefresh
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }

                val tr = trendingDef.await()
                val sched = schedDef.await()

                // Emit immediate above-the-fold UI state before secondary sections load
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    refreshing = false,
                    actualSource = tr.actualSource,
                    isFallback = tr.isFallback,
                    isOfflineCached = tr.isCachedOffline,
                    error = if (tr.isCachedOffline) "ERR NET // OFFLINE // SHOWING CACHED DATA" else null,
                    trending = tr.items.take(12),
                    airingToday = sched?.first?.take(8).orEmpty()
                )

                // Wave 2 (Secondary sections staged with BACKGROUND priority to avoid 5-way burst)
                val seaDef = async {
                    runCatching {
                        animeRepo.getSeasonal(
                            src,
                            season,
                            year,
                            showAdult = settings.showAdult,
                            allowFallback = settings.fallbackChain,
                            forceRefresh = forceRefresh,
                            priority = RequestPriority.BACKGROUND
                        )
                    }.getOrNull()
                }
                val topDef = async {
                    runCatching {
                        animeRepo.browse(
                            src,
                            AnimeFilter(sort = SortOption.SCORE),
                            page = 1,
                            showAdult = settings.showAdult,
                            allowFallback = settings.fallbackChain,
                            forceRefresh = forceRefresh,
                            priority = RequestPriority.BACKGROUND
                        )
                    }.getOrNull()
                }
                val popDef = async {
                    runCatching {
                        animeRepo.browse(
                            src,
                            AnimeFilter(sort = SortOption.POPULARITY),
                            page = 1,
                            showAdult = settings.showAdult,
                            allowFallback = settings.fallbackChain,
                            forceRefresh = forceRefresh,
                            priority = RequestPriority.BACKGROUND
                        )
                    }.getOrNull()
                }

                val sea = seaDef.await()
                val top = topDef.await()
                val pop = popDef.await()

                _uiState.value = _uiState.value.copy(
                    seasonal = sea?.items?.take(6) ?: _uiState.value.seasonal,
                    topRated = top?.items?.take(5) ?: _uiState.value.topRated,
                    mostPopular = pop?.items?.take(5) ?: _uiState.value.mostPopular
                )

                // Prefetch Detail core of #1 visible trending anime only when idle + Wi-Fi + not Data Saver
                val net = NetworkMonitor.status.value
                val dataSaver = settings.resolveDataSaver(net)
                val firstTrending = tr.items.firstOrNull()
                if (firstTrending != null && net.isOnline && net.isWifi && !dataSaver) {
                    delay(450L)
                    runCatching {
                        animeRepo.getDetailCore(
                            source = firstTrending.source,
                            id = firstTrending.id,
                            forceRefresh = false,
                            priority = RequestPriority.BACKGROUND
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: TerminalApiException) {
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    refreshing = false,
                    error = e.terminalMessage
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    refreshing = false,
                    error = "ERR NET // ${e.message?.take(48) ?: "FAILED TO LOAD HOME"}"
                )
            }
        }
    }

    companion object {
        fun currentSeasonAndYear(): Pair<String, Int> {
            val cal = Calendar.getInstance()
            val month = cal.get(Calendar.MONTH)
            val year = cal.get(Calendar.YEAR)
            val season = when (month) {
                0, 1, 2 -> "WINTER"
                3, 4, 5 -> "SPRING"
                6, 7, 8 -> "SUMMER"
                else -> "FALL"
            }
            return season to year
        }
    }
}
