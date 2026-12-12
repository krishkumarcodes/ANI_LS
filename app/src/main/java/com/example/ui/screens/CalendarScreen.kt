package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AiringScheduleItem
import com.example.data.model.AnimeSource
import com.example.ui.components.TuiAsciiEmpty
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiErrorBanner
import com.example.ui.components.TuiFormatters
import com.example.ui.components.TuiPosterImage
import com.example.ui.components.TuiSkeletonBlock
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.AppViewModel
import com.example.ui.viewmodel.CalendarUiState
import com.example.ui.viewmodel.CalendarViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val FULL_DAY_NAMES = listOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY")

@Composable
fun CalendarScreen(
    appViewModel: AppViewModel,
    calendarViewModel: CalendarViewModel = viewModel()
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    val state = calendarViewModel.uiState.collectAsStateWithLifecycle().value
    val libraryMap = appViewModel.libraryMap.collectAsStateWithLifecycle().value
    val todayDayIdx = remember { CalendarUiState.currentMondayBasedDayIndex() }
    val nowSec = remember(state.weekItems, state.selectedDayIndex) { System.currentTimeMillis() / 1000L }

    val dayFiltered = remember(
        state.weekItems,
        state.selectedDayIndex,
        state.scheduleSource,
        state.myListOnly,
        libraryMap
    ) {
        val base = if (state.scheduleSource == AnimeSource.JIKAN) {
            state.weekItems
        } else {
            state.weekItems.filter { item ->
                val c = Calendar.getInstance().apply { timeInMillis = item.airingAtSeconds * 1000L }
                val idx = when (c.get(Calendar.DAY_OF_WEEK)) {
                    Calendar.MONDAY -> 0
                    Calendar.TUESDAY -> 1
                    Calendar.WEDNESDAY -> 2
                    Calendar.THURSDAY -> 3
                    Calendar.FRIDAY -> 4
                    Calendar.SATURDAY -> 5
                    else -> 6
                }
                idx == state.selectedDayIndex
            }
        }
        val listFiltered = if (state.myListOnly) {
            base.filter { libraryMap.containsKey(it.anime.uid) }
        } else base

        listFiltered.sortedWith(
            compareByDescending<AiringScheduleItem> {
                libraryMap.containsKey(it.anime.uid)
            }.thenBy { it.airingAtSeconds }
        )
    }

    val myListCountOnDay = remember(dayFiltered, libraryMap) {
        dayFiltered.count { libraryMap.containsKey(it.anime.uid) }
    }
    val isSelectedToday = state.weekOffset == 0 && state.selectedDayIndex == todayDayIdx
    val airedItems = remember(dayFiltered, nowSec, isSelectedToday, state.scheduleSource) {
        if (state.scheduleSource == AnimeSource.JIKAN || !isSelectedToday) emptyList()
        else dayFiltered.filter { it.airingAtSeconds <= nowSec }
    }
    val upcomingItems = remember(dayFiltered, nowSec, isSelectedToday, state.scheduleSource) {
        if (state.scheduleSource == AnimeSource.JIKAN || !isSelectedToday) dayFiltered
        else dayFiltered.filter { it.airingAtSeconds > nowSec }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .border(1.dp, colors.line)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Row 1: Week navigation + Today
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TuiBtn(label = "<", minHeight = 36.dp, onClick = { calendarViewModel.shiftWeek(-1) })
                    Text(
                        text = "WEEK ${state.weekNumber.toString().padStart(2, '0')} · ${state.weekRangeLabel}",
                        style = type.microLabel,
                        color = colors.ink
                    )
                    TuiBtn(label = ">", minHeight = 36.dp, onClick = { calendarViewModel.shiftWeek(1) })
                }

                if (state.weekOffset != 0 || state.selectedDayIndex != todayDayIdx) {
                    TuiBtn(
                        label = "TODAY",
                        minHeight = 36.dp,
                        variant = TuiBtnVariant.ACCENT,
                        onClick = { calendarViewModel.jumpToToday() }
                    )
                }
            }

            // Row 2: ALL ANIME | MY LIST + Schedule source badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TuiChip(
                        label = "ALL ANIME",
                        selected = !state.myListOnly,
                        minHeight = 34.dp,
                        onClick = { calendarViewModel.toggleMyListOnly(false) }
                    )
                    TuiChip(
                        label = "MY LIST",
                        selected = state.myListOnly,
                        minHeight = 34.dp,
                        onClick = { calendarViewModel.toggleMyListOnly(true) }
                    )
                }

                Text(
                    text = if (state.isFallback) "SCHEDULE SRC: ${state.scheduleSource.shortCode} (FALLBACK)" else "SCHEDULE SRC: ${state.scheduleSource.shortCode}",
                    style = type.microLabel,
                    color = if (state.isFallback) colors.warn else colors.inkDim
                )
            }

            state.sourceNotice?.let { notice ->
                Text(
                    text = notice,
                    style = type.microLabel,
                    color = colors.warn
                )
            }

            // Row 3: 7-day MON..SUN strip with counts & Today underline
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val days = state.weekDates.ifEmpty {
                    listOf("MON" to "", "TUE" to "", "WED" to "", "THU" to "", "FRI" to "", "SAT" to "", "SUN" to "")
                }
                days.forEachIndexed { idx, (dayLbl, dateNum) ->
                    val selected = idx == state.selectedDayIndex
                    val isToday = state.weekOffset == 0 && idx == todayDayIdx
                    val cnt = state.dayCounts[idx]
                    val badge = cnt?.toString() ?: "·"
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (selected) colors.selBg else colors.bg, RoundedCornerShape(2.dp))
                            .border(
                                1.dp,
                                when {
                                    selected -> colors.selBg
                                    isToday -> colors.accent
                                    else -> colors.line
                                },
                                RoundedCornerShape(2.dp)
                            )
                            .clickable { calendarViewModel.selectDay(idx) }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = dayLbl,
                            style = type.microLabel,
                            color = if (selected) colors.selFg else colors.ink
                        )
                        if (dateNum.isNotBlank()) {
                            Text(
                                text = dateNum,
                                style = type.microLabel,
                                color = if (selected) colors.selSub else colors.inkDim
                            )
                        }
                        Text(
                            text = badge,
                            style = type.microLabel,
                            color = if (selected) colors.selSub else if (cnt != null && cnt > 0) colors.accentText else colors.inkDim
                        )
                        Spacer(Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.75f)
                                .height(2.dp)
                                .background(
                                    if (isToday) colors.accent
                                    else Color.Transparent
                                )
                        )
                    }
                }
            }
        }

        val dayName = FULL_DAY_NAMES.getOrElse(state.selectedDayIndex) { "TODAY" }
        val dateNum = state.weekDates.getOrNull(state.selectedDayIndex)?.second.orEmpty()

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.error != null) {
                item {
                    TuiErrorBanner(
                        message = state.error!!,
                        onRetry = { calendarViewModel.refresh() },
                        onSwitchSource = { calendarViewModel.tryAnotherSource() }
                    )
                }
            }

            item {
                Text(
                    text = "$dayName $dateNum // ${dayFiltered.size} EPISODES // $myListCountOnDay FROM YOUR LIST",
                    style = type.microLabel,
                    color = colors.inkDim
                )
            }

            if (state.loading) {
                items(5) { TuiSkeletonBlock(height = 72.dp) }
            } else if (dayFiltered.isEmpty()) {
                item {
                    TuiAsciiEmpty(
                        title = "NO SCHEDULED RELEASES",
                        subtitle = if (state.myListOnly) "No anime from your list airs on this day." else "No scheduled airings found for this day."
                    )
                }
            } else {
                if (airedItems.isNotEmpty()) {
                    items(airedItems, key = { "aired_${it.anime.uid}_${it.episode}_${it.airingAtSeconds}" }) { item ->
                        CalendarItemRow(
                            item = item,
                            entry = libraryMap[item.anime.uid],
                            isJikan = state.scheduleSource == AnimeSource.JIKAN,
                            isAired = true,
                            nowSec = nowSec,
                            titleLanguage = settings.titleLanguage,
                            onOpen = { appViewModel.navigateToDetail(item.anime.source, item.anime.id) },
                            onQuickAdd = { appViewModel.openQuickAdd(item.anime) }
                        )
                    }
                }

                if (airedItems.isNotEmpty() && upcomingItems.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(text = "NOW", style = type.microLabel, color = colors.accentText)
                            Box(Modifier.weight(1f)) { TuiDottedDivider(color = colors.accent) }
                        }
                    }
                }

                items(upcomingItems, key = { "up_${it.anime.uid}_${it.episode}_${it.airingAtSeconds}" }) { item ->
                    CalendarItemRow(
                        item = item,
                        entry = libraryMap[item.anime.uid],
                        isJikan = state.scheduleSource == AnimeSource.JIKAN,
                        isAired = false,
                        nowSec = nowSec,
                        titleLanguage = settings.titleLanguage,
                        onOpen = { appViewModel.navigateToDetail(item.anime.source, item.anime.id) },
                        onQuickAdd = { appViewModel.openQuickAdd(item.anime) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarItemRow(
    item: AiringScheduleItem,
    entry: com.example.data.model.LibraryEntry?,
    isJikan: Boolean,
    isAired: Boolean,
    nowSec: Long,
    titleLanguage: com.example.data.model.TitleLanguage,
    onOpen: () -> Unit,
    onQuickAdd: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val inList = entry != null
    val title = item.anime.title.preferred(titleLanguage)
    val timeStr = if (isJikan) {
        "SCHED"
    } else {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.airingAtSeconds * 1000L))
    }
    val subStatus = when {
        isJikan -> "EP ${item.episode.toString().padStart(2, '0')}"
        isAired -> "✓ AIRED $timeStr"
        item.airingAtSeconds > nowSec -> {
            val diff = item.airingAtSeconds - nowSec
            val hrs = diff / 3600
            val mins = (diff % 3600) / 60
            "IN ${hrs}h ${mins}m"
        }
        else -> "UPCOMING"
    }

    val metaLine = listOfNotNull(
        item.anime.format?.let { TuiFormatters.formatMediaType(it) },
        TuiFormatters.formatGenresTruncated(item.anime.genres, 2).takeIf { it.isNotBlank() }
    ).joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(2.dp))
            .border(
                1.dp,
                if (inList) colors.accent else colors.line,
                RoundedCornerShape(2.dp)
            )
            .clickable(onClick = onOpen)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (inList) {
                Text(text = "●", style = type.microLabel, color = colors.accentText)
            }
            Text(
                text = timeStr,
                style = type.h2,
                color = when {
                    isAired -> colors.inkDim
                    inList -> colors.accentText
                    else -> colors.ink
                }
            )
            Text(
                text = "EP ${item.episode.toString().padStart(2, '0')}",
                style = type.microLabel,
                color = colors.inkDim
            )
        }

        TuiPosterImage(
            poster = item.anime.poster,
            targetWidthDp = 44,
            isPinnedOffline = inList,
            isAdult = item.anime.resolvedIsAdult,
            title = title,
            coverColorHex = item.anime.poster.color,
            modifier = Modifier.size(width = 44.dp, height = 62.dp)
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = type.bodyCompact,
                color = if (isAired) colors.inkDim else colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(subStatus, metaLine.takeIf { it.isNotBlank() }).joinToString(" // "),
                style = type.microLabel,
                color = colors.inkDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        TuiBtn(
            label = if (inList) "✓ IN LIST" else "+ LIST",
            minHeight = 36.dp,
            onClick = onQuickAdd,
            variant = if (inList) TuiBtnVariant.SOLID else TuiBtnVariant.OUTLINE
        )
    }
}
