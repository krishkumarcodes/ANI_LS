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
import com.example.data.model.HomeSectionId
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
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
import java.util.concurrent.ConcurrentHashMap

data class HomeCategoryData(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val items: List<Anime> = emptyList(),
    val anchorTitle: String? = null
)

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
    val airingToday: List<AiringScheduleItem> = emptyList(),
    val airingTodayTotalCount: Int = 0,
    val spotlightGenre: String = "Action",
    val categories: Map<HomeSectionId, HomeCategoryData> = emptyMap()
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AniLsApplication
    private val animeRepo = app.animeRepository
    private val libraryRepo = app.libraryRepository
    private val settingsRepo = app.settingsRepository

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private val categoryJobs = ConcurrentHashMap<HomeSectionId, Job>()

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
                    categoryJobs.values.forEach { it.cancel() }
                    categoryJobs.clear()
                    _uiState.value = _uiState.value.copy(categories = emptyMap())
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
        categoryJobs.values.forEach { it.cancel() }
        categoryJobs.clear()
        _uiState.value = _uiState.value.copy(categories = emptyMap())
        loadHome(sourceOverride = _uiState.value.activeSource, forceRefresh = true)
    }

    fun selectSpotlightGenre(genre: String) {
        _uiState.value = _uiState.value.copy(spotlightGenre = genre)
        ensureCategoryLoaded(HomeSectionId.GENRE_SPOTLIGHT, force = true)
    }

    fun rerollPlanPicks(entries: List<LibraryEntry>) {
        val plan = entries.filter { it.status == LibraryStatus.PLAN_TO_WATCH }
            .shuffled()
            .take(6)
            .map { it.toSnapshotAnime() }
        _uiState.value = _uiState.value.copy(
            categories = _uiState.value.categories + (HomeSectionId.FROM_PLAN to HomeCategoryData(
                loading = false,
                loaded = true,
                items = plan
            ))
        )
    }

    fun ensureCategoryLoaded(
        id: HomeSectionId,
        entries: List<LibraryEntry> = emptyList(),
        force: Boolean = false
    ) {
        val existing = _uiState.value.categories[id]
        if (!force && existing != null && (existing.loading || existing.loaded)) return

        if (id == HomeSectionId.FROM_PLAN) {
            rerollPlanPicks(entries)
            return
        }

        categoryJobs[id]?.cancel()
        categoryJobs[id] = viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            val src = s.primarySource
            val prevCat = _uiState.value.categories[id] ?: HomeCategoryData()
            _uiState.value = _uiState.value.copy(
                categories = _uiState.value.categories + (id to prevCat.copy(loading = true))
            )

            try {
                val (items, anchor) = when (id) {
                    HomeSectionId.RECOMMENDATIONS -> {
                        val allEntries = if (entries.isNotEmpty()) entries else libraryRepo.entriesFlow.first()
                        val seed = allEntries
                            .filter { it.status == LibraryStatus.WATCHING || it.status == LibraryStatus.COMPLETED }
                            .maxByOrNull { it.updatedAt }
                        if (seed != null) {
                            val recs = animeRepo.getRecommendationsFor(seed.toSnapshotAnime()).take(10)
                            recs to seed.displayTitle(s.titleLanguage)
                        } else {
                            emptyList<Anime>() to null
                        }
                    }
                    HomeSectionId.UPCOMING -> {
                        val res = animeRepo.browse(
                            src,
                            AnimeFilter(status = "UPCOMING", sort = SortOption.POPULARITY),
                            page = 1,
                            showAdult = s.showAdult,
                            allowFallback = s.fallbackChain,
                            priority = RequestPriority.BACKGROUND
                        )
                        res.items.take(10) to null
                    }
                    HomeSectionId.TOP_AIRING -> {
                        val res = animeRepo.browse(
                            src,
                            AnimeFilter(status = "AIRING", sort = SortOption.SCORE),
                            page = 1,
                            showAdult = s.showAdult,
                            allowFallback = s.fallbackChain,
                            priority = RequestPriority.BACKGROUND
                        )
                        res.items.take(10) to null
                    }
                    HomeSectionId.TOP_MOVIES -> {
                        val res = animeRepo.browse(
                            src,
                            AnimeFilter(format = "MOVIE", sort = SortOption.SCORE),
                            page = 1,
                            showAdult = s.showAdult,
                            allowFallback = s.fallbackChain,
                            priority = RequestPriority.BACKGROUND
                        )
                        res.items.take(10) to null
                    }
                    HomeSectionId.MOST_FAVORITED -> {
                        val res = animeRepo.browse(
                            src,
                            AnimeFilter(sort = SortOption.POPULARITY, minScoreTenths = 75),
                            page = 1,
                            showAdult = s.showAdult,
                            allowFallback = s.fallbackChain,
                            priority = RequestPriority.BACKGROUND
                        )
                        res.items.take(10) to null
                    }
                    HomeSectionId.HIDDEN_GEMS -> {
                        val res = animeRepo.browse(
                            src,
                            AnimeFilter(sort = SortOption.SCORE, minScoreTenths = 80),
                            page = 3,
                            showAdult = s.showAdult,
                            allowFallback = s.fallbackChain,
                            priority = RequestPriority.BACKGROUND
                        )
                        val gems = res.items.filter { (it.popularityRank ?: it.popularity ?: 1500) >= 800 }
                            .ifEmpty { res.items }
                        gems.take(10) to null
                    }
                    HomeSectionId.UPDATED_THIS_WEEK -> {
                        val res = animeRepo.browse(
                            src,
                            AnimeFilter(status = "AIRING", sort = SortOption.TRENDING),
                            page = 1,
                            showAdult = s.showAdult,
                            allowFallback = s.fallbackChain,
                            priority = RequestPriority.BACKGROUND
                        )
                        res.items.take(10) to null
                    }
                    HomeSectionId.GENRE_SPOTLIGHT -> {
                        val g = _uiState.value.spotlightGenre
                        val res = animeRepo.browse(
                            src,
                            AnimeFilter(genres = listOf(g), sort = SortOption.POPULARITY),
                            page = 1,
                            showAdult = s.showAdult,
                            allowFallback = s.fallbackChain,
                            priority = RequestPriority.BACKGROUND
                        )
                        res.items.take(10) to g
                    }
                    else -> emptyList<Anime>() to null
                }

                _uiState.value = _uiState.value.copy(
                    categories = _uiState.value.categories + (id to HomeCategoryData(
                        loading = false,
                        loaded = true,
                        items = items,
                        anchorTitle = anchor
                    ))
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.value = _uiState.value.copy(
                    categories = _uiState.value.categories + (id to HomeCategoryData(
                        loading = false,
                        loaded = true,
                        items = emptyList()
                    ))
                )
            }
        }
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
                val dedupedSched = sched?.first
                    ?.distinctBy { it.anime.uid to it.episode }
                    ?.sortedBy { it.airingAtSeconds }
                    .orEmpty()

                _uiState.value = _uiState.value.copy(
                    loading = false,
                    refreshing = false,
                    actualSource = tr.actualSource,
                    isFallback = tr.isFallback,
                    isOfflineCached = tr.isCachedOffline,
                    error = if (tr.isCachedOffline) "ERR NET // OFFLINE // SHOWING CACHED DATA" else null,
                    trending = tr.items.take(12),
                    airingToday = dedupedSched,
                    airingTodayTotalCount = dedupedSched.size
                )

                // Wave 2 (Secondary sections staged with BACKGROUND priority)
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
