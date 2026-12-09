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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Calendar

data class CalendarUiState(
    val source: AnimeSource = AnimeSource.ANILIST,
    val weekOffset: Int = 0,
    val selectedDayIndex: Int = currentMondayBasedDayIndex(),
    val myListOnly: Boolean = false,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val isOfflineCached: Boolean = false,
    val error: String? = null,
    val weekItems: List<AiringScheduleItem> = emptyList(),
    val weekDates: List<Pair<String, String>> = emptyList()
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

    init {
        viewModelScope.launch {
            settingsRepo.settingsFlow
                .map { (if (it.primarySource == AnimeSource.JIKAN) AnimeSource.JIKAN else AnimeSource.ANILIST) to it.fallbackChain }
                .distinctUntilChanged()
                .collect { (src, _) ->
                    _uiState.value = _uiState.value.copy(source = src)
                    loadWeek(_uiState.value.weekOffset, forceRefresh = false)
                }
        }
    }

    fun selectDay(index: Int) {
        _uiState.value = _uiState.value.copy(selectedDayIndex = index.coerceIn(0, 6))
        if (_uiState.value.source == AnimeSource.JIKAN) {
            loadWeek(_uiState.value.weekOffset, forceRefresh = false)
        }
    }

    fun shiftWeek(delta: Int) {
        loadWeek(_uiState.value.weekOffset + delta, forceRefresh = false)
    }

    fun switchSource(source: AnimeSource) {
        val target = if (source == AnimeSource.JIKAN) AnimeSource.JIKAN else AnimeSource.ANILIST
        animeRepo.resetSourceHealth(target)
        _uiState.value = _uiState.value.copy(source = target)
        loadWeek(_uiState.value.weekOffset, forceRefresh = false)
    }

    fun toggleMyListOnly() {
        _uiState.value = _uiState.value.copy(myListOnly = !_uiState.value.myListOnly)
    }

    fun refresh() {
        loadWeek(_uiState.value.weekOffset, forceRefresh = true)
    }

    private fun loadWeek(weekOffset: Int, forceRefresh: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val settings = settingsRepo.settingsFlow.first()
            val src = _uiState.value.source
            val mondayCal = Calendar.getInstance().apply {
                firstDayOfWeek = Calendar.MONDAY
                set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.WEEK_OF_YEAR, weekOffset)
            }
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
                weekDates = dates,
                loading = !forceRefresh,
                refreshing = forceRefresh,
                error = null
            )

            try {
                val dayIdx = _uiState.value.selectedDayIndex
                val selectedFullDay = dayFull[dayIdx]
                val (items, isCached) = animeRepo.getWeeklySchedule(
                    source = src,
                    startEpochSec = startSec,
                    endEpochSec = endSec,
                    weekdayName = selectedFullDay,
                    allowFallback = settings.fallbackChain,
                    forceRefresh = forceRefresh
                )
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    refreshing = false,
                    weekItems = items,
                    isOfflineCached = isCached,
                    error = if (isCached) "ERR NET // OFFLINE // SHOWING CACHED SCHEDULE" else null
                )

                // Prefetch adjacent day on Jikan only when idle + Wi-Fi + not Data Saver
                val net = NetworkMonitor.status.value
                if (src == AnimeSource.JIKAN && net.isOnline && net.isWifi && !settings.resolveDataSaver(net)) {
                    delay(600L)
                    val nextDay = dayFull[(dayIdx + 1) % 7]
                    runCatching {
                        animeRepo.getWeeklySchedule(
                            source = AnimeSource.JIKAN,
                            startEpochSec = startSec,
                            endEpochSec = endSec,
                            weekdayName = nextDay,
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
                    error = "ERR NET // ${e.message?.take(42) ?: "SCHEDULE FAILED"}"
                )
            }
        }
    }
}
