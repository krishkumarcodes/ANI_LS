package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AniLsApplication
import com.example.data.api.NetworkMonitor
import com.example.data.api.TerminalApiException
import com.example.data.model.AiringScheduleItem
import com.example.data.model.AnimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar

data class CalendarUiState(
    val globalSource: AnimeSource = AnimeSource.ANILIST,
    val scheduleSource: AnimeSource = AnimeSource.ANILIST,
    val isFallback: Boolean = false,
    val sourceNotice: String? = null,
    val weekOffset: Int = 0,
    val weekNumber: Int = Calendar.getInstance().get(Calendar.WEEK_OF_YEAR),
    val weekRangeLabel: String = "",
    val selectedDayIndex: Int = currentMondayBasedDayIndex(),
    val myListOnly: Boolean = false,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val isOfflineCached: Boolean = false,
    val error: String? = null,
    val weekItems: List<AiringScheduleItem> = emptyList(),
    val weekDates: List<Pair<String, String>> = emptyList(),
    val dayCounts: Map<Int, Int> = emptyMap()
) {
    companion object {
        fun currentMondayBasedDayIndex(): Int {
            val dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
            return when (dow) {
                Calendar.MONDAY -> 0
                Calendar.TUESDAY -> 1
                Calendar.WEDNESDAY -> 2
                Calendar.THURSDAY -> 3
                Calendar.FRIDAY -> 4
                Calendar.SATURDAY -> 5
                else -> 6
            }
        }
    }
}

class CalendarViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AniLsApplication
    private val animeRepo = app.animeRepository
    private val settingsRepo = app.settingsRepository

    private val _uiState = MutableStateFlow(CalendarUiState())
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    private data class CalPrefsKey(
        val primary: AnimeSource,
        val fallback: Boolean,
        val showAdult: Boolean,
        val enabled: Map<AnimeSource, Boolean>,
        val rev: Long
    )

    init {
        viewModelScope.launch {
            combine(settingsRepo.settingsFlow, animeRepo.recoverRevision) { s, rev ->
                CalPrefsKey(s.primarySource, s.fallbackChain, s.showAdult, s.enabledProviders, rev)
            }
                .distinctUntilChanged()
                .collect { (primary, _, _, _, rev) ->
                    val effective = if (primary == AnimeSource.KITSU) AnimeSource.ANILIST else primary
                    val notice = if (primary == AnimeSource.KITSU) {
                        "KITSU HAS NO SCHEDULE API — USING AL / SH / MAL"
                    } else null
                    _uiState.value = _uiState.value.copy(
                        globalSource = primary,
                        scheduleSource = effective,
                        sourceNotice = notice
                    )
                    loadWeek(_uiState.value.weekOffset, forceRefresh = rev > 0)
                }
        }
    }

    fun selectDay(index: Int) {
        val clamped = index.coerceIn(0, 6)
        _uiState.value = _uiState.value.copy(selectedDayIndex = clamped)
        if (_uiState.value.scheduleSource == AnimeSource.JIKAN) {
            loadWeek(_uiState.value.weekOffset, forceRefresh = false)
        }
    }

    fun shiftWeek(delta: Int) {
        loadWeek(_uiState.value.weekOffset + delta, forceRefresh = false)
    }

    fun jumpToToday() {
        _uiState.value = _uiState.value.copy(selectedDayIndex = CalendarUiState.currentMondayBasedDayIndex())
        loadWeek(0, forceRefresh = false)
    }

    fun toggleMyListOnly(value: Boolean? = null) {
        _uiState.value = _uiState.value.copy(myListOnly = value ?: !_uiState.value.myListOnly)
    }

    fun tryAnotherSource() {
        viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            val schedCapable = listOf(AnimeSource.ANILIST, AnimeSource.SHIKIMORI, AnimeSource.JIKAN)
                .filter { s.isProviderEnabled(it) }
                .ifEmpty { listOf(AnimeSource.ANILIST, AnimeSource.SHIKIMORI, AnimeSource.JIKAN) }
            val next = schedCapable.firstOrNull { it != _uiState.value.scheduleSource } ?: schedCapable.first()
            _uiState.value = _uiState.value.copy(scheduleSource = next)
            loadWeek(_uiState.value.weekOffset, forceRefresh = true)
        }
    }

    fun refresh() {
        NetworkMonitor.reprobe(app)
        loadWeek(_uiState.value.weekOffset, forceRefresh = true)
    }

    private fun loadWeek(weekOffset: Int, forceRefresh: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val settings = settingsRepo.settingsFlow.first()
            animeRepo.updateSettingsSnapshot(settings)
            val src = _uiState.value.scheduleSource
            val mondayCal = Calendar.getInstance().apply {
                firstDayOfWeek = Calendar.MONDAY
                set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.WEEK_OF_YEAR, weekOffset)
            }
            val sundayCal = (mondayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 6) }
            val months = arrayOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
            val monD = mondayCal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
            val sunD = sundayCal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
            val monM = months[mondayCal.get(Calendar.MONTH)]
            val sunM = months[sundayCal.get(Calendar.MONTH)]
            val rangeStr = if (monM == sunM) "$monD–$sunD $sunM" else "$monD $monM–$sunD $sunM"
            val weekNum = mondayCal.get(Calendar.WEEK_OF_YEAR)

            val dayLabels = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
            val dayFull = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
            val dates = (0..6).map { offset ->
                val c = (mondayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
                val dateNum = "${c.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')}.${(c.get(Calendar.MONTH) + 1).toString().padStart(2, '0')}"
                dayLabels[offset] to dateNum
            }

            val startSec = mondayCal.timeInMillis / 1000L
            val endSec = startSec + 7L * 86400L

            _uiState.value = _uiState.value.copy(
                weekOffset = weekOffset,
                weekNumber = weekNum,
                weekRangeLabel = rangeStr,
                weekDates = dates,
                loading = !forceRefresh,
                refreshing = forceRefresh,
                error = null
            )

            try {
                val dayIdx = _uiState.value.selectedDayIndex
                val selectedFullDay = dayFull[dayIdx]
                val res = animeRepo.getWeeklySchedule(
                    source = src,
                    startEpochSec = startSec,
                    endEpochSec = endSec,
                    weekdayName = selectedFullDay,
                    showAdult = settings.showAdult,
                    allowFallback = settings.fallbackChain,
                    forceRefresh = forceRefresh
                )
                val deduped = res.items.distinctBy { it.anime.uid to it.episode }.sortedBy { it.airingAtSeconds }

                val counts = mutableMapOf<Int, Int>()
                if (res.actualSource == AnimeSource.ANILIST || res.actualSource == AnimeSource.SHIKIMORI) {
                    val cal = Calendar.getInstance()
                    deduped.forEach { item ->
                        cal.timeInMillis = item.airingAtSeconds * 1000L
                        val dIdx = when (cal.get(Calendar.DAY_OF_WEEK)) {
                            Calendar.MONDAY -> 0
                            Calendar.TUESDAY -> 1
                            Calendar.WEDNESDAY -> 2
                            Calendar.THURSDAY -> 3
                            Calendar.FRIDAY -> 4
                            Calendar.SATURDAY -> 5
                            else -> 6
                        }
                        counts[dIdx] = (counts[dIdx] ?: 0) + 1
                    }
                } else {
                    counts[dayIdx] = deduped.size
                }

                _uiState.value = _uiState.value.copy(
                    loading = false,
                    refreshing = false,
                    scheduleSource = res.actualSource,
                    isFallback = res.isFallback,
                    weekItems = deduped,
                    dayCounts = counts,
                    isOfflineCached = res.isCachedOffline,
                    error = if (res.isCachedOffline) "ERR NET // SHOWING CACHED SCHEDULE" else null
                )

                val net = NetworkMonitor.status.value
                if (res.actualSource == AnimeSource.JIKAN && net.isWifi && !settings.resolveDataSaver(net)) {
                    delay(600L)
                    val nextDay = dayFull[(dayIdx + 1) % 7]
                    runCatching {
                        animeRepo.getWeeklySchedule(
                            source = AnimeSource.JIKAN,
                            startEpochSec = startSec,
                            endEpochSec = endSec,
                            weekdayName = nextDay,
                            showAdult = settings.showAdult,
                            allowFallback = false,
                            forceRefresh = false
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
                    error = "ERR NET // ${e.message?.take(60) ?: "SCHEDULE FAILED"}"
                )
            }
        }
    }
}
