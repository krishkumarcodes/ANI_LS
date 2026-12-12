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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

data class HomeCategoryData(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val items: List<Anime> = emptyList(),
    val anchorTitle: String? = null,
    val error: String? = null
)

data class HomeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val airingLoading: Boolean = false,
    val seasonalLoading: Boolean = false,
    val seasonalError: String? = null,
    val topRatedLoading: Boolean = false,
    val topRatedError: String? = null,
    val mostPopularLoading: Boolean = false,
    val mostPopularError: String? = null,
    val activeSource: AnimeSource = AnimeSource.ANILIST,
    val actualSource: AnimeSource = AnimeSource.ANILIST,
    val isFallback: Boolean = false,
    val isOfflineCached: Boolean = false,
    val error: String? = null,
    val autoRecoverNote: String? = null,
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
    private var schedJob: Job? = null
    private var wave2Job: Job? = null
    private val sectionRetryJobs = ConcurrentHashMap<HomeSectionId, Job>()
    private val categoryJobs = ConcurrentHashMap<HomeSectionId, Job>()
    private val categorySemaphore = Semaphore(1)
    @Volatile
    private var wave2Active: Boolean = false
    private var autoRecoverAttempted = false

    private data class HomePrefsKey(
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
            combine(settingsRepo.settingsFlow, animeRepo.recoverRevision) { s, rev ->
                HomePrefsKey(
                    s.primarySource,
                    s.showAdult,
                    s.fallbackChain,
                    s.enabledProviders,
                    s.providerOrder,
                    s.customBaseUrls,
                    rev
                )
            }
                .distinctUntilChanged()
                .collect { prefs ->
                    categoryJobs.values.forEach { it.cancel() }
                    categoryJobs.clear()
                    _uiState.value = _uiState.value.copy(categories = emptyMap())
                    loadHome(sourceOverride = prefs.source, forceRefresh = prefs.recoverRev > 0)
                }
        }

        // One-shot 15s auto-recovery watchdog if Home has 0 items and a provider actually passes self-test
        viewModelScope.launch {
            delay(15_000L)
            if (autoRecoverAttempted) return@launch
            val st = _uiState.value
            if (!st.loading && st.trending.isEmpty() && st.seasonal.isEmpty()) {
                autoRecoverAttempted = true
                val report = runCatching { animeRepo.runSelfTest() }.getOrNull()
                if (report != null && report.anyPassed) {
                    val passingProvider = AnimeSource.entries.firstOrNull { src ->
                        report.checks.any { it.id == src.name && it.passed }
                    }
                    animeRepo.recoverAll()
                    val curSettings = settingsRepo.settingsFlow.first()
                    if (passingProvider != null && curSettings.primarySource != passingProvider) {
                        settingsRepo.updatePrimarySource(passingProvider)
                    } else {
                        loadHome(sourceOverride = passingProvider ?: curSettings.primarySource, forceRefresh = true)
                    }
                    _uiState.value = _uiState.value.copy(
                        autoRecoverNote = "AUTO-RECOVERED VIA ${passingProvider?.shortCode ?: "RETRY"}"
                    )
                }
            }
        }
    }

    fun switchSource(source: AnimeSource) {
        viewModelScope.launch {
            animeRepo.resetSourceHealth(source)
            if (settingsRepo.settingsFlow.first().primarySource != source) {
                settingsRepo.updatePrimarySource(source)
            } else {
                loadHome(sourceOverride = source, forceRefresh = true)
            }
        }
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

    fun refresh() {
        NetworkMonitor.reprobe(app)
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

    fun retryHomeSection(id: HomeSectionId) {
        if (id !in setOf(HomeSectionId.THIS_SEASON, HomeSectionId.TOP_RATED, HomeSectionId.MOST_POPULAR)) {
            ensureCategoryLoaded(id, force = true)
            return
        }
        sectionRetryJobs[id]?.cancel()
        sectionRetryJobs[id] = viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            val src = s.primarySource
            val (season, year) = currentSeasonAndYear()
            when (id) {
                HomeSectionId.THIS_SEASON -> {
                    _uiState.value = _uiState.value.copy(seasonalLoading = true, seasonalError = null)
                    try {
                        val sea = animeRepo.getSeasonal(
                            src,
                            season,
                            year,
                            showAdult = s.showAdult,
                            allowFallback = s.fallbackChain,
                            forceRefresh = true,
                            priority = RequestPriority.USER
                        )
                        _uiState.value = _uiState.value.copy(
                            seasonalLoading = false,
                            seasonalError = null,
                            seasonal = sea.items.distinctBy { it.uid }.take(6)
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        _uiState.value = _uiState.value.copy(
                            seasonalLoading = false,
                            seasonalError = t.message?.take(42) ?: "SEASONAL FAILED"
                        )
                    }
                }
                HomeSectionId.TOP_RATED -> {
                    _uiState.value = _uiState.value.copy(topRatedLoading = true, topRatedError = null)
                    try {
                        val top = animeRepo.browse(
                            src,
                            AnimeFilter(sort = SortOption.SCORE),
                            page = 1,
                            showAdult = s.showAdult,
                            allowFallback = s.fallbackChain,
                            forceRefresh = true,
                            priority = RequestPriority.USER
                        )
                        _uiState.value = _uiState.value.copy(
                            topRatedLoading = false,
                            topRatedError = null,
                            topRated = top.items.distinctBy { it.uid }.take(5)
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        _uiState.value = _uiState.value.copy(
                            topRatedLoading = false,
                            topRatedError = t.message?.take(42) ?: "TOP RATED FAILED"
                        )
                    }
                }
                HomeSectionId.MOST_POPULAR -> {
                    _uiState.value = _uiState.value.copy(mostPopularLoading = true, mostPopularError = null)
                    try {
                        val pop = animeRepo.browse(
                            src,
                            AnimeFilter(sort = SortOption.POPULARITY),
                            page = 1,
                            showAdult = s.showAdult,
                            allowFallback = s.fallbackChain,
                            forceRefresh = true,
                            priority = RequestPriority.USER
                        )
                        _uiState.value = _uiState.value.copy(
                            mostPopularLoading = false,
                            mostPopularError = null,
                            mostPopular = pop.items.distinctBy { it.uid }.take(5)
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        _uiState.value = _uiState.value.copy(
                            mostPopularLoading = false,
                            mostPopularError = t.message?.take(42) ?: "POPULAR FAILED"
                        )
                    }
                }
                else -> {}
            }
        }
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
            while (_uiState.value.loading || (!force && wave2Active)) {
                delay(80L)
            }
            val reqPriority = if (force) RequestPriority.USER else RequestPriority.BACKGROUND
            val s = settingsRepo.settingsFlow.first()
            val src = s.primarySource
            val prevCat = _uiState.value.categories[id] ?: HomeCategoryData()
            _uiState.value = _uiState.value.copy(
                categories = _uiState.value.categories + (id to prevCat.copy(loading = true, error = null))
            )

            try {
                val (items, anchor) = categorySemaphore.withPermit {
                    if (!force) delay(220L)
                    when (id) {
                        HomeSectionId.RECOMMENDATIONS -> {
                            val allEntries = if (entries.isNotEmpty()) entries else libraryRepo.entriesFlow.first()
                            val seed = allEntries
                                .filter { it.status == LibraryStatus.WATCHING || it.status == LibraryStatus.COMPLETED }
                                .maxByOrNull { it.updatedAt }
                            if (seed != null) {
                                val recs = animeRepo.getRecommendationsFor(seed.toSnapshotAnime(), showAdult = s.showAdult)
                                    .distinctBy { it.uid }
                                    .take(10)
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
                                forceRefresh = force,
                                priority = reqPriority
                            )
                            res.items.distinctBy { it.uid }.take(10) to null
                        }
                        HomeSectionId.TOP_AIRING -> {
                            val res = animeRepo.browse(
                                src,
                                AnimeFilter(status = "AIRING", sort = SortOption.SCORE),
                                page = 1,
                                showAdult = s.showAdult,
                                allowFallback = s.fallbackChain,
                                forceRefresh = force,
                                priority = reqPriority
                            )
                            res.items.distinctBy { it.uid }.take(10) to null
                        }
                        HomeSectionId.TOP_MOVIES -> {
                            val res = animeRepo.browse(
                                src,
                                AnimeFilter(format = "MOVIE", sort = SortOption.SCORE),
                                page = 1,
                                showAdult = s.showAdult,
                                allowFallback = s.fallbackChain,
                                forceRefresh = force,
                                priority = reqPriority
                            )
                            res.items.distinctBy { it.uid }.take(10) to null
                        }
                        HomeSectionId.MOST_FAVORITED -> {
                            val res = animeRepo.browse(
                                src,
                                AnimeFilter(sort = SortOption.POPULARITY, minScoreTenths = 75),
                                page = 1,
                                showAdult = s.showAdult,
                                allowFallback = s.fallbackChain,
                                forceRefresh = force,
                                priority = reqPriority
                            )
                            res.items.distinctBy { it.uid }.take(10) to null
                        }
                        HomeSectionId.HIDDEN_GEMS -> {
                            val res = animeRepo.browse(
                                src,
                                AnimeFilter(sort = SortOption.SCORE, minScoreTenths = 80),
                                page = 3,
                                showAdult = s.showAdult,
                                allowFallback = s.fallbackChain,
                                forceRefresh = force,
                                priority = reqPriority
                            )
                            val gems = res.items.filter { (it.popularityRank ?: it.popularity ?: 1500) >= 800 }
                                .ifEmpty { res.items }
                            gems.distinctBy { it.uid }.take(10) to null
                        }
                        HomeSectionId.UPDATED_THIS_WEEK -> {
                            val res = animeRepo.browse(
                                src,
                                AnimeFilter(status = "AIRING", sort = SortOption.TRENDING),
                                page = 1,
                                showAdult = s.showAdult,
                                allowFallback = s.fallbackChain,
                                forceRefresh = force,
                                priority = reqPriority
                            )
                            res.items.distinctBy { it.uid }.take(10) to null
                        }
                        HomeSectionId.GENRE_SPOTLIGHT -> {
                            val g = _uiState.value.spotlightGenre
                            val res = animeRepo.browse(
                                src,
                                AnimeFilter(genres = listOf(g), sort = SortOption.POPULARITY),
                                page = 1,
                                showAdult = s.showAdult,
                                allowFallback = s.fallbackChain,
                                forceRefresh = force,
                                priority = reqPriority
                            )
                            res.items.distinctBy { it.uid }.take(10) to g
                        }
                        else -> emptyList<Anime>() to null
                    }
                }

                _uiState.value = _uiState.value.copy(
                    categories = _uiState.value.categories + (id to HomeCategoryData(
                        loading = false,
                        loaded = true,
                        items = items.distinctBy { it.uid },
                        anchorTitle = anchor
                    ))
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.value = _uiState.value.copy(
                    categories = _uiState.value.categories + (id to HomeCategoryData(
                        loading = false,
                        loaded = true,
                        items = emptyList(),
                        error = t.message?.take(42) ?: "SECTION FAILED"
                    ))
                )
            }
        }
    }

    fun loadHome(sourceOverride: AnimeSource? = null, forceRefresh: Boolean = false) {
        loadJob?.cancel()
        schedJob?.cancel()
        wave2Job?.cancel()
        sectionRetryJobs.values.forEach { it.cancel() }
        sectionRetryJobs.clear()
        wave2Active = true

        loadJob = viewModelScope.launch {
            val settings = settingsRepo.settingsFlow.first()
            animeRepo.updateSettingsSnapshot(settings)
            val src = sourceOverride ?: settings.primarySource
            val (season, year) = currentSeasonAndYear()
            val sourceChanged = _uiState.value.activeSource != src
            _uiState.value = _uiState.value.copy(
                loading = (!forceRefresh && _uiState.value.trending.isEmpty()) || sourceChanged,
                refreshing = forceRefresh,
                airingLoading = true,
                seasonalLoading = true,
                seasonalError = null,
                topRatedLoading = true,
                topRatedError = null,
                mostPopularLoading = true,
                mostPopularError = null,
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

                // Airing schedule runs independently so slow calendar endpoints never block Trending or Wave 2
                schedJob = launch {
                    try {
                        val sched = animeRepo.getWeeklySchedule(
                            src,
                            calStart,
                            calEnd,
                            weekdayName,
                            showAdult = settings.showAdult,
                            allowFallback = settings.fallbackChain,
                            forceRefresh = forceRefresh,
                            maxPages = 1
                        )
                        val dedupedSched = sched.items
                            .distinctBy { it.anime.uid to it.episode }
                            .sortedBy { it.airingAtSeconds }
                        _uiState.value = _uiState.value.copy(
                            airingLoading = false,
                            airingToday = dedupedSched,
                            airingTodayTotalCount = dedupedSched.size
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        _uiState.value = _uiState.value.copy(airingLoading = false)
                    }
                }

                val tr = animeRepo.browse(
                    src,
                    AnimeFilter(sort = SortOption.TRENDING),
                    page = 1,
                    showAdult = settings.showAdult,
                    allowFallback = settings.fallbackChain,
                    forceRefresh = forceRefresh,
                    priority = RequestPriority.USER
                )

                val safeTrending = if (settings.showAdult) tr.items else tr.items.filterNot { it.resolvedIsAdult }
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    refreshing = false,
                    actualSource = tr.actualSource,
                    isFallback = tr.isFallback,
                    isOfflineCached = tr.isCachedOffline,
                    error = if (tr.isCachedOffline) "ERR NET // SHOWING CACHED DATA" else null,
                    trending = safeTrending.distinctBy { it.uid }.take(12)
                )

                // Wave 2 secondary feeds run as independent incremental children with small stagger
                val activeWave2 = launch {
                    val seaJob = launch {
                        try {
                            val sea = animeRepo.getSeasonal(
                                src,
                                season,
                                year,
                                showAdult = settings.showAdult,
                                allowFallback = settings.fallbackChain,
                                forceRefresh = forceRefresh,
                                priority = RequestPriority.BACKGROUND
                            )
                            _uiState.value = _uiState.value.copy(
                                seasonalLoading = false,
                                seasonalError = null,
                                seasonal = sea.items.distinctBy { it.uid }.take(6)
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            _uiState.value = _uiState.value.copy(
                                seasonalLoading = false,
                                seasonalError = t.message?.take(42) ?: "SEASONAL FAILED"
                            )
                        }
                    }

                    val topJob = launch {
                        delay(140L)
                        try {
                            val top = animeRepo.browse(
                                src,
                                AnimeFilter(sort = SortOption.SCORE),
                                page = 1,
                                showAdult = settings.showAdult,
                                allowFallback = settings.fallbackChain,
                                forceRefresh = forceRefresh,
                                priority = RequestPriority.BACKGROUND
                            )
                            _uiState.value = _uiState.value.copy(
                                topRatedLoading = false,
                                topRatedError = null,
                                topRated = top.items.distinctBy { it.uid }.take(5)
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            _uiState.value = _uiState.value.copy(
                                topRatedLoading = false,
                                topRatedError = t.message?.take(42) ?: "TOP RATED FAILED"
                            )
                        }
                    }

                    val popJob = launch {
                        delay(280L)
                        try {
                            val pop = animeRepo.browse(
                                src,
                                AnimeFilter(sort = SortOption.POPULARITY),
                                page = 1,
                                showAdult = settings.showAdult,
                                allowFallback = settings.fallbackChain,
                                forceRefresh = forceRefresh,
                                priority = RequestPriority.BACKGROUND
                            )
                            _uiState.value = _uiState.value.copy(
                                mostPopularLoading = false,
                                mostPopularError = null,
                                mostPopular = pop.items.distinctBy { it.uid }.take(5)
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            _uiState.value = _uiState.value.copy(
                                mostPopularLoading = false,
                                mostPopularError = t.message?.take(42) ?: "POPULAR FAILED"
                            )
                        }
                    }

                    seaJob.join()
                    topJob.join()
                    popJob.join()
                    wave2Active = false
                }
                wave2Job = activeWave2
                activeWave2.join()

                val net = NetworkMonitor.status.value
                val dataSaver = settings.resolveDataSaver(net)
                val firstTrending = safeTrending.firstOrNull()
                if (firstTrending != null && net.isWifi && !dataSaver) {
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
                wave2Active = false
                throw e
            } catch (e: TerminalApiException) {
                wave2Active = false
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    refreshing = false,
                    seasonalLoading = false,
                    topRatedLoading = false,
                    mostPopularLoading = false,
                    error = e.terminalMessage
                )
            } catch (e: Exception) {
                wave2Active = false
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    refreshing = false,
                    seasonalLoading = false,
                    topRatedLoading = false,
                    mostPopularLoading = false,
                    error = "ERR NET // ${e.message?.take(64) ?: "FAILED TO LOAD HOME"}"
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
