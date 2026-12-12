package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AniLsApplication
import com.example.data.api.HttpDebugLog
import com.example.data.api.HttpLogEntry
import com.example.data.api.MockFailMode
import com.example.data.api.NetworkMonitor
import com.example.data.api.ProviderFailureStats
import com.example.data.model.Anime
import com.example.data.model.AnimeSource
import com.example.data.model.AppFontOption
import com.example.data.model.AppSettings
import com.example.data.model.AppThemeMode
import com.example.data.model.DataSaverMode
import com.example.data.model.FontSizeScale
import com.example.data.model.HdPostersMode
import com.example.data.model.HomeSectionConfig
import com.example.data.model.HomeSectionId
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import com.example.data.model.NameFontOption
import com.example.data.model.NetworkStatusState
import com.example.data.model.PosterFxMode
import com.example.data.model.SelfTestCheckResult
import com.example.data.model.SelfTestReport
import com.example.data.model.SourceHealthInfo
import com.example.data.model.SourceStatus
import com.example.data.model.TitleLanguage
import com.example.data.model.ViewMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class BootState(
    val visible: Boolean = true,
    val progressSegments: Int = 2,
    val sourceStatus: Map<AnimeSource, SourceHealthInfo> = AnimeSource.entries.associateWith {
        SourceHealthInfo(it, SourceStatus.CHECKING)
    },
    val ready: Boolean = false
)

data class ToastState(
    val message: String,
    val undoLabel: String? = null,
    val onUndo: (() -> Unit)? = null
)

sealed interface AppNavigationEvent {
    data class OpenTab(
        val tabRoute: String,
        val listStatus: LibraryStatus? = null,
        val searchQuery: String? = null,
        val genreFilter: String? = null,
        val studioFilter: String? = null,
        val seasonPreset: Boolean = false
    ) : AppNavigationEvent

    data class OpenDetail(val source: AnimeSource, val id: String) : AppNavigationEvent
    data object TriggerExport : AppNavigationEvent
    data object TriggerImport : AppNavigationEvent
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AniLsApplication
    val settingsRepo = app.settingsRepository
    val animeRepo = app.animeRepository
    val libraryRepo = app.libraryRepository

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val networkStatus: StateFlow<NetworkStatusState> = NetworkMonitor.status

    val isDataSaverActive: StateFlow<Boolean> = combine(settings, networkStatus) { s, net ->
        s.resolveDataSaver(net)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val libraryEntries: StateFlow<List<LibraryEntry>> = libraryRepo.entriesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val libraryMap: StateFlow<Map<String, LibraryEntry>> = libraryEntries
        .map { list -> list.associateBy { it.uid } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val activityHeatmap: StateFlow<Map<String, Int>> = libraryRepo.activityHeatmapFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val commandHistory: StateFlow<List<String>> = settingsRepo.commandHistoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val serverHealth: StateFlow<Map<AnimeSource, SourceHealthInfo>> = animeRepo.serverHealth

    val debugLogs: StateFlow<List<HttpLogEntry>> = HttpDebugLog.entries
    val sessionBytesUsed: StateFlow<Long> = HttpDebugLog.sessionBytesUsed
    val providerStats: StateFlow<Map<String, ProviderFailureStats>> = HttpDebugLog.statsByProvider
    val appErrors: StateFlow<List<String>> = HttpDebugLog.errors
    val mockFailMode: StateFlow<MockFailMode> = HttpDebugLog.mockFailMode

    private val _imageCacheBytes = MutableStateFlow(0L)
    val imageCacheBytes: StateFlow<Long> = _imageCacheBytes.asStateFlow()

    private val _bootState = MutableStateFlow(BootState())
    val bootState: StateFlow<BootState> = _bootState.asStateFlow()

    private val _toastState = MutableStateFlow<ToastState?>(null)
    val toastState: StateFlow<ToastState?> = _toastState.asStateFlow()

    private val _quickAddAnime = MutableStateFlow<Anime?>(null)
    val quickAddAnime: StateFlow<Anime?> = _quickAddAnime.asStateFlow()

    private val _sourceSheetOpen = MutableStateFlow(false)
    val sourceSheetOpen: StateFlow<Boolean> = _sourceSheetOpen.asStateFlow()

    private val _cmdBarOpen = MutableStateFlow(false)
    val cmdBarOpen: StateFlow<Boolean> = _cmdBarOpen.asStateFlow()

    private val _terminalOutput = MutableStateFlow<List<String>>(emptyList())
    val terminalOutput: StateFlow<List<String>> = _terminalOutput.asStateFlow()

    private val _helpOutput = MutableStateFlow<List<String>?>(null)
    val helpOutput: StateFlow<List<String>?> = _helpOutput.asStateFlow()

    private val _selfTestRunning = MutableStateFlow(false)
    val selfTestRunning: StateFlow<Boolean> = _selfTestRunning.asStateFlow()

    private val _selfTestReport = MutableStateFlow<SelfTestReport?>(null)
    val selfTestReport: StateFlow<SelfTestReport?> = _selfTestReport.asStateFlow()

    private val _singleProviderTesting = MutableStateFlow<AnimeSource?>(null)
    val singleProviderTesting: StateFlow<AnimeSource?> = _singleProviderTesting.asStateFlow()

    private val _recovering = MutableStateFlow(false)
    val recovering: StateFlow<Boolean> = _recovering.asStateFlow()

    private val _navEvents = MutableSharedFlow<AppNavigationEvent>(extraBufferCapacity = 8)
    val navEvents = _navEvents.asSharedFlow()

    init {
        viewModelScope.launch { settingsRepo.migrateAdultPreferenceIfNeeded() }
        viewModelScope.launch {
            settings.collect { s ->
                animeRepo.updateSettingsSnapshot(s)
            }
        }
        runBootSequence()
        refreshImageCacheStats()
    }

    private fun runBootSequence() {
        viewModelScope.launch {
            _bootState.value = BootState(visible = true, progressSegments = 5)
            val pingJob = launch {
                try {
                    animeRepo.pingAllSources(onlyEnabled = true) { partial ->
                        val answered = partial.values.count { it.status != SourceStatus.CHECKING }
                        _bootState.value = _bootState.value.copy(
                            progressSegments = (6 + answered * 3).coerceAtMost(18),
                            sourceStatus = partial
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Advisory probe only; boot proceeds cleanly regardless
                }
            }
            withTimeoutOrNull(950L) { pingJob.join() }
            _bootState.value = _bootState.value.copy(
                progressSegments = 20,
                ready = true
            )
            delay(180L)
            _bootState.value = _bootState.value.copy(visible = false)

            val prevCrash = HttpDebugLog.errors.value.firstOrNull { it.startsWith("PREV CRASH:") }
            if (prevCrash != null) {
                showToast("RECOVERED FROM PREVIOUS ERROR // SEE SYS > DEBUG")
            }
        }
    }

    fun repingSources() {
        viewModelScope.launch {
            NetworkMonitor.reprobe(app)
            val statusMap = try {
                animeRepo.pingAllSources(onlyEnabled = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                emptyMap()
            }
            val upList = statusMap.entries
                .filter { it.value.status == SourceStatus.OK || it.value.status == SourceStatus.SLOW }
                .joinToString(",") { it.key.shortCode }
            showToast(if (upList.isNotBlank()) "ONLINE: $upList" else "ERR // ALL SERVERS UNREACHABLE")
        }
    }

    fun runSelfTest() {
        if (_selfTestRunning.value) return
        viewModelScope.launch {
            _selfTestRunning.value = true
            val runningChecks = mutableListOf<SelfTestCheckResult>()
            _selfTestReport.value = SelfTestReport(System.currentTimeMillis(), emptyList())
            try {
                val report = animeRepo.runSelfTest { check ->
                    runningChecks.add(check)
                    _selfTestReport.value = SelfTestReport(System.currentTimeMillis(), runningChecks.toList())
                }
                _selfTestReport.value = report
                val passCount = report.checks.count { it.passed }
                showToast("SELF-TEST DONE: $passCount/${report.checks.size} PASSED")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast("SELF-TEST ERROR: ${e.message?.take(40) ?: "FAILED"}")
            } finally {
                _selfTestRunning.value = false
            }
        }
    }

    fun testProvider(source: AnimeSource) {
        if (_singleProviderTesting.value != null) return
        viewModelScope.launch {
            _singleProviderTesting.value = source
            try {
                val res = animeRepo.testSingleProvider(source)
                if (res.passed) {
                    showToast("${source.shortCode} OK (${res.durationMs}ms · ${res.itemsCount} ITEMS)")
                } else {
                    showToast("${source.shortCode} FAIL: ${res.errorNote?.take(36) ?: "ERR"}")
                }
            } finally {
                _singleProviderTesting.value = null
            }
        }
    }

    fun recoverConnectionAndCaches() {
        if (_recovering.value) return
        viewModelScope.launch {
            _recovering.value = true
            try {
                animeRepo.recoverAll()
                withContext(Dispatchers.IO) { app.clearImageCache() }
                _imageCacheBytes.value = 0L
                showToast("RECOVERED // BREAKERS & CACHES RESET")
            } finally {
                _recovering.value = false
            }
        }
    }

    fun refreshImageCacheStats() {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { app.getImageCacheBytes() }
            _imageCacheBytes.value = bytes
        }
    }

    fun clearImageCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.clearImageCache() }
            _imageCacheBytes.value = 0L
            showToast("IMAGE CACHE CLEARED")
        }
    }

    fun setMockFailMode(mode: MockFailMode) {
        HttpDebugLog.setMockFailMode(mode)
        showToast("MOCK_FAIL → ${mode.label}")
    }

    fun clearDebugLog() {
        HttpDebugLog.clear()
        showToast("DEBUG LOG CLEARED")
    }

    fun skipBoot() {
        _bootState.value = _bootState.value.copy(visible = false)
    }

    fun showToast(message: String, undoLabel: String? = null, onUndo: (() -> Unit)? = null) {
        _toastState.value = ToastState(message, undoLabel, onUndo)
    }

    fun dismissToast() {
        _toastState.value = null
    }

    fun openQuickAdd(anime: Anime) {
        _quickAddAnime.value = anime
    }

    fun closeQuickAdd() {
        _quickAddAnime.value = null
    }

    fun setSourceSheetOpen(open: Boolean) {
        _sourceSheetOpen.value = open
    }

    fun toggleCmdBar(open: Boolean? = null) {
        _cmdBarOpen.value = open ?: !_cmdBarOpen.value
    }

    fun closeHelpOutput() {
        _helpOutput.value = null
    }

    fun clearTerminalOutput() {
        _terminalOutput.value = emptyList()
    }

    fun addOrUpdateStatus(anime: Anime, status: LibraryStatus) {
        viewModelScope.launch {
            val prev = libraryRepo.addOrUpdateStatus(anime, status)
            val title = anime.title.preferred(settings.value.titleLanguage)
            showToast(
                message = "${if (prev == null) "ADDED" else "UPDATED"}: $title → ${status.label}",
                undoLabel = "UNDO",
                onUndo = {
                    viewModelScope.launch {
                        if (prev == null) libraryRepo.removeEntry(anime.uid)
                        else libraryRepo.restoreSnapshot(prev)
                    }
                }
            )
        }
    }

    fun incrementEpisode(uid: String, delta: Int) {
        viewModelScope.launch {
            val (prev, updated) = libraryRepo.incrementEpisode(uid, delta)
            if (prev != null && updated != null && prev.episodesWatched != updated.episodesWatched) {
                val title = updated.displayTitle(settings.value.titleLanguage)
                val promoTag = if (prev.status == LibraryStatus.PLAN_TO_WATCH && updated.status == LibraryStatus.WATCHING) {
                    " → WATCHING"
                } else ""
                showToast(
                    message = "$title // EP ${updated.episodesWatched.toString().padStart(2, '0')}$promoTag",
                    undoLabel = "UNDO",
                    onUndo = {
                        viewModelScope.launch { libraryRepo.restoreSnapshot(prev) }
                    }
                )
            }
        }
    }

    fun updateScore(uid: String, score: Int) {
        viewModelScope.launch {
            val existing = libraryRepo.getEntry(uid) ?: return@launch
            libraryRepo.upsertEntry(existing.copy(userScore = score.coerceIn(0, 10)), recordWatchEvent = false)
            showToast(if (score > 0) "SCORE SET: $score / 10" else "SCORE CLEARED")
        }
    }

    fun removeFromLibrary(uid: String) {
        viewModelScope.launch {
            val prev = libraryRepo.removeEntry(uid)
            if (prev != null) {
                val title = prev.displayTitle(settings.value.titleLanguage)
                showToast(
                    message = "REMOVED: $title",
                    undoLabel = "UNDO",
                    onUndo = {
                        viewModelScope.launch { libraryRepo.restoreSnapshot(prev) }
                    }
                )
            }
        }
    }

    fun toggleFavorite(anime: Anime) {
        viewModelScope.launch {
            val nowFav = libraryRepo.toggleFavorite(anime)
            val title = anime.title.preferred(settings.value.titleLanguage)
            showToast(if (nowFav) "FAVORITED: $title" else "UNFAVORITED: $title")
        }
    }

    fun toggleFavoriteByUid(uid: String, title: String) {
        viewModelScope.launch {
            val nowFav = libraryRepo.toggleFavoriteByUid(uid)
            showToast(if (nowFav) "FAVORITED: $title" else "UNFAVORITED: $title")
        }
    }

    fun navigateToDetail(source: AnimeSource, id: String) {
        _navEvents.tryEmit(AppNavigationEvent.OpenDetail(source, id))
    }

    fun navigateToFindWithGenre(genre: String) {
        _navEvents.tryEmit(AppNavigationEvent.OpenTab("find", genreFilter = genre))
    }

    fun navigateToFindWithStudio(studio: String) {
        _navEvents.tryEmit(AppNavigationEvent.OpenTab("find", studioFilter = studio))
    }

    fun navigateToFindSeasonal() {
        _navEvents.tryEmit(AppNavigationEvent.OpenTab("find", seasonPreset = true))
    }

    fun navigateToFindBrowse() {
        _navEvents.tryEmit(AppNavigationEvent.OpenTab("find"))
    }

    fun navigateToList(status: LibraryStatus? = null) {
        _navEvents.tryEmit(AppNavigationEvent.OpenTab("list", listStatus = status))
    }

    fun navigateToCalendar() {
        _navEvents.tryEmit(AppNavigationEvent.OpenTab("cal"))
    }

    fun navigateToStats() {
        _navEvents.tryEmit(AppNavigationEvent.OpenTab("sys"))
    }

    fun setTheme(mode: AppThemeMode) = viewModelScope.launch { settingsRepo.updateTheme(mode) }
    fun setFont(font: AppFontOption) = viewModelScope.launch { settingsRepo.updateFont(font) }
    fun setNameFont(font: NameFontOption) = viewModelScope.launch { settingsRepo.updateNameFont(font) }
    fun setFontSize(scale: FontSizeScale) = viewModelScope.launch { settingsRepo.updateFontSize(scale) }
    fun setTitleLang(lang: TitleLanguage) = viewModelScope.launch { settingsRepo.updateTitleLang(lang) }

    fun setPrimarySource(source: AnimeSource) = viewModelScope.launch {
        animeRepo.resetSourceHealth(source)
        val cur = settings.value
        if (!cur.isProviderEnabled(source)) {
            settingsRepo.updateEnabledProviders(cur.enabledProviders + (source to true))
        }
        settingsRepo.updatePrimarySource(source)
        showToast("SRC → ${source.displayName}")
    }

    fun switchToNextSource() {
        val cur = settings.value
        val candidates = cur.orderedEnabledSources(cur.primarySource)
        val next = candidates.firstOrNull { it != cur.primarySource } ?: candidates.first()
        setPrimarySource(next)
    }

    fun setFallbackChain(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateFallbackChain(enabled) }
    fun setShowAdult(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateShowAdult(enabled) }
    fun setBlurExplicitPosters(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateBlurExplicitPosters(enabled) }

    fun setProviderEnabled(source: AnimeSource, enabled: Boolean) = viewModelScope.launch {
        val cur = settings.value
        val nextMap = cur.enabledProviders.toMutableMap().apply { put(source, enabled) }
        if (nextMap.values.none { it }) {
            showToast("AT LEAST 1 PROVIDER MUST STAY ENABLED")
            return@launch
        }
        settingsRepo.updateEnabledProviders(nextMap)
        if (!enabled && cur.primarySource == source) {
            val replacement = cur.providerOrder.firstOrNull { nextMap[it] == true } ?: AnimeSource.ANILIST
            settingsRepo.updatePrimarySource(replacement)
            showToast("${source.shortCode} DISABLED // SRC → ${replacement.shortCode}")
        }
    }

    fun moveProviderOrder(source: AnimeSource, delta: Int) = viewModelScope.launch {
        val list = settings.value.providerOrder.toMutableList()
        val idx = list.indexOf(source)
        if (idx == -1) return@launch
        val targetIdx = (idx + delta).coerceIn(0, list.lastIndex)
        if (targetIdx == idx) return@launch
        list.removeAt(idx)
        list.add(targetIdx, source)
        settingsRepo.updateProviderOrder(list)
    }

    fun setCustomBaseUrl(source: AnimeSource, url: String) = viewModelScope.launch {
        settingsRepo.updateCustomBaseUrl(source, url)
        animeRepo.clearCache()
        showToast(if (url.isBlank()) "${source.shortCode} BASE URL RESET" else "${source.shortCode} BASE URL SAVED")
    }

    fun setPosterFx(mode: PosterFxMode) = viewModelScope.launch { settingsRepo.updatePosterFx(mode) }
    fun setGrain(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateGrain(enabled) }
    fun setScanlines(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateScanlines(enabled) }
    fun setHaptics(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateHaptics(enabled) }
    fun setDefaultViewMode(mode: ViewMode) = viewModelScope.launch { settingsRepo.updateDefaultViewMode(mode) }
    fun setFindGridColumns(cols: Int) = viewModelScope.launch { settingsRepo.updateFindGridColumns(cols) }
    fun setDataSaverMode(mode: DataSaverMode) = viewModelScope.launch {
        settingsRepo.updateDataSaverMode(mode)
        showToast("DATA SAVER → ${mode.label}")
    }
    fun setHdPostersMode(mode: HdPostersMode) = viewModelScope.launch {
        settingsRepo.updateHdPostersMode(mode)
        showToast("HD POSTERS → ${mode.label}")
    }
    fun setImageCacheMb(mb: Int) = viewModelScope.launch {
        settingsRepo.updateImageCacheMb(mb)
        showToast("IMAGE CACHE LIMIT → $mb MB")
    }
    fun setTapToLoadImages(enabled: Boolean) = viewModelScope.launch {
        settingsRepo.updateTapToLoadImages(enabled)
    }

    fun setUserName(name: String, markOnboarded: Boolean = true) = viewModelScope.launch {
        settingsRepo.updateUserName(name, markOnboarded)
    }
    fun setAvatarPreset(preset: Int) = viewModelScope.launch { settingsRepo.updateAvatarPreset(preset) }
    fun randomizeAvatarSeed() = viewModelScope.launch { settingsRepo.randomizeAvatarSeed() }
    fun setGreetingEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateGreetingEnabled(enabled) }
    fun markProfileOnboarded() = viewModelScope.launch { settingsRepo.markProfileOnboarded() }

    fun setHomeSections(sections: List<HomeSectionConfig>) = viewModelScope.launch {
        settingsRepo.updateHomeSections(sections)
    }

    fun toggleHomeSectionCollapsed(id: HomeSectionId) = viewModelScope.launch {
        val updated = settings.value.homeSections.map {
            if (it.id == id) it.copy(collapsed = !it.collapsed) else it
        }
        settingsRepo.updateHomeSections(updated)
    }

    fun resetHomeLayout() = viewModelScope.launch {
        settingsRepo.updateHomeSections(HomeSectionConfig.defaults())
        showToast("HOME LAYOUT RESET")
    }

    fun clearCache() = viewModelScope.launch {
        animeRepo.clearCache()
        showToast("API CACHE CLEARED")
    }

    fun resetApp() = viewModelScope.launch {
        libraryRepo.resetAllData()
        animeRepo.clearCache()
        withContext(Dispatchers.IO) { app.clearImageCache() }
        _imageCacheBytes.value = 0L
        settingsRepo.resetAll()
        showToast("ALL LOCAL DATA RESET")
    }

    private fun appendTerminalLine(vararg lines: String) {
        _terminalOutput.value = (_terminalOutput.value + lines).takeLast(40)
    }

    fun executeCommand(rawInput: String) {
        val cmd = rawInput.trim()
        if (cmd.isBlank()) return
        viewModelScope.launch { settingsRepo.recordCommandHistory(cmd) }
        appendTerminalLine("> $cmd")

        val lower = cmd.lowercase()
        val parts = lower.split(Regex("\\s+"), limit = 2)
        val verb = parts[0]
        val arg = parts.getOrNull(1)?.trim().orEmpty()
        val rawArg = cmd.substringAfter(' ', "").trim()

        when (verb) {
            "search", "s", "find" -> {
                if (rawArg.isNotBlank()) {
                    appendTerminalLine("OK // SEARCH → $rawArg")
                    _navEvents.tryEmit(AppNavigationEvent.OpenTab("find", searchQuery = rawArg))
                } else {
                    appendTerminalLine("OK // OPEN FIND")
                    _navEvents.tryEmit(AppNavigationEvent.OpenTab("find"))
                }
                _cmdBarOpen.value = false
            }
            "src", "source" -> {
                val target = when (arg) {
                    "anilist", "al" -> AnimeSource.ANILIST
                    "jikan", "mal" -> AnimeSource.JIKAN
                    "kitsu", "kt" -> AnimeSource.KITSU
                    "shikimori", "sh" -> AnimeSource.SHIKIMORI
                    else -> null
                }
                if (target != null) {
                    setPrimarySource(target)
                    appendTerminalLine("OK // SRC → ${target.displayName}")
                    _cmdBarOpen.value = false
                } else {
                    appendTerminalLine("ERR: UNKNOWN SOURCE '$arg' (al | mal | kt | sh)")
                }
            }
            "theme" -> {
                val mode = when (arg) {
                    "paper" -> AppThemeMode.PAPER
                    "ink" -> AppThemeMode.INK
                    "blueprint" -> AppThemeMode.BLUEPRINT
                    "phosphor" -> AppThemeMode.PHOSPHOR
                    "amber" -> AppThemeMode.AMBER
                    "slate" -> AppThemeMode.SLATE
                    "sakura" -> AppThemeMode.SAKURA
                    "concrete" -> AppThemeMode.CONCRETE
                    "system", "auto" -> AppThemeMode.SYSTEM
                    else -> null
                }
                if (mode != null) {
                    setTheme(mode)
                    appendTerminalLine("OK // THEME → ${mode.label}")
                    showToast("THEME → ${mode.label}")
                    _cmdBarOpen.value = false
                } else {
                    appendTerminalLine("ERR: UNKNOWN THEME '$arg'")
                }
            }
            "font" -> {
                val font = AppFontOption.entries.firstOrNull {
                    arg.isNotBlank() && it.displayName.lowercase().contains(arg)
                }
                if (font != null) {
                    setFont(font)
                    appendTerminalLine("OK // FONT → ${font.displayName.uppercase()}")
                    showToast("FONT → ${font.displayName.uppercase()}")
                    _cmdBarOpen.value = false
                } else {
                    appendTerminalLine("ERR: UNKNOWN FONT '$arg'")
                }
            }
            "name" -> {
                if (rawArg.isNotBlank()) {
                    setUserName(rawArg, markOnboarded = true)
                    appendTerminalLine("OK // OPERATOR → ${rawArg.take(16).uppercase()}")
                    showToast("OPERATOR → ${rawArg.take(16).uppercase()}")
                } else {
                    appendTerminalLine("ERR: USAGE: name <your name>")
                }
            }
            "list", "lst" -> {
                val st = when (arg) {
                    "watching", "watch" -> LibraryStatus.WATCHING
                    "completed", "done" -> LibraryStatus.COMPLETED
                    "hold", "onhold", "on hold" -> LibraryStatus.ON_HOLD
                    "dropped", "drop" -> LibraryStatus.DROPPED
                    "plan", "ptw" -> LibraryStatus.PLAN_TO_WATCH
                    else -> null
                }
                appendTerminalLine("OK // LIST → ${st?.label ?: "ALL"}")
                _navEvents.tryEmit(AppNavigationEvent.OpenTab("list", listStatus = st))
                _cmdBarOpen.value = false
            }
            "random", "rand" -> {
                appendTerminalLine("OK // FETCHING RANDOM ANIME...")
                _cmdBarOpen.value = false
                viewModelScope.launch {
                    showToast("FETCHING RANDOM ANIME…")
                    val s = settings.value
                    val pick = animeRepo.getRandomPopular(s.primarySource, s.showAdult)
                    if (pick != null) {
                        _navEvents.tryEmit(AppNavigationEvent.OpenDetail(pick.source, pick.id))
                    } else {
                        showToast("ERR // COULD NOT FETCH RANDOM TITLE")
                    }
                }
            }
            "recover" -> {
                appendTerminalLine("OK // RECOVERING SOURCES & CACHES...")
                recoverConnectionAndCaches()
                _cmdBarOpen.value = false
            }
            "export" -> {
                appendTerminalLine("OK // EXPORT LIBRARY")
                _cmdBarOpen.value = false
                _navEvents.tryEmit(AppNavigationEvent.TriggerExport)
            }
            "import" -> {
                appendTerminalLine("OK // IMPORT LIBRARY")
                _cmdBarOpen.value = false
                _navEvents.tryEmit(AppNavigationEvent.TriggerImport)
            }
            "clear" -> {
                _terminalOutput.value = emptyList()
            }
            "help", "?" -> {
                appendTerminalLine(
                    "ANI_LS // COMMANDS:",
                    "  search <text>       :: Search catalog",
                    "  src al|mal|kt|sh    :: Switch API source",
                    "  theme <name>        :: paper|ink|blueprint|phosphor|amber|slate|sakura|concrete|system",
                    "  font <name>         :: geist|jetbrains|fragment|ibm|space|martian|silkscreen",
                    "  name <text>         :: Set operator name",
                    "  list <status>       :: watching|completed|hold|dropped|plan",
                    "  random|recover|export|import|clear"
                )
            }
            else -> {
                appendTerminalLine("ERR: UNKNOWN COMMAND, TYPE help")
            }
        }
    }
}
