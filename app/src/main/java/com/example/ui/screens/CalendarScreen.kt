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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AnimeSource
import com.example.data.model.LibraryStatus
import com.example.ui.components.TuiAsciiEmpty
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiErrorBanner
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

    val dayFiltered = remember(
        state.weekItems,
        state.selectedDayIndex,
        state.source,
        state.myListOnly,
        libraryMap
    ) {
        val base = if (state.source == AnimeSource.JIKAN) {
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

        // Pin WATCHING items to the top
        listFiltered.sortedWith(
            compareByDescending<com.example.data.model.AiringScheduleItem> {
                libraryMap[it.anime.uid]?.status == LibraryStatus.WATCHING
            }.thenBy { it.airingAtSeconds }
        )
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TuiBtn(label = "<", onClick = { calendarViewModel.shiftWeek(-1) })
                    TuiBtn(
                        label = if (state.weekOffset == 0) "THIS WEEK" else "WK ${if (state.weekOffset > 0) "+${state.weekOffset}" else state.weekOffset}",
                        onClick = { calendarViewModel.refresh() }
                    )
                    TuiBtn(label = ">", onClick = { calendarViewModel.shiftWeek(1) })
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TuiChip(
                        label = if (state.myListOnly) "MY LIST" else "ALL",
                        selected = state.myListOnly,
                        onClick = { calendarViewModel.toggleMyListOnly() }
                    )
                    TuiChip(
                        label = "AL",
                        selected = state.source == AnimeSource.ANILIST,
                        onClick = { calendarViewModel.switchSource(AnimeSource.ANILIST) }
                    )
                    TuiChip(
                        label = "MAL",
                        selected = state.source == AnimeSource.JIKAN,
                        onClick = { calendarViewModel.switchSource(AnimeSource.JIKAN) }
                    )
                }
            }

            // 7-day MON..SUN strip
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
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (selected) colors.ink else colors.bg, RoundedCornerShape(2.dp))
                            .border(
                                1.dp,
                                if (isToday) colors.accent else colors.line,
                                RoundedCornerShape(2.dp)
                            )
                            .clickable { calendarViewModel.selectDay(idx) }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = dayLbl,
                            style = type.microLabel,
                            color = if (selected) colors.bg else colors.ink
                        )
                        if (dateNum.isNotBlank()) {
                            Text(
                                text = dateNum,
                                style = type.microLabel,
                                color = if (selected) colors.bg.copy(alpha = 0.7f) else colors.inkDim
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.7f)
                                .height(2.dp)
                                .background(
                                    if (isToday) colors.accent
                                    else androidx.compose.ui.graphics.Color.Transparent
                                )
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.error != null) {
                item {
                    TuiErrorBanner(message = state.error!!, onRetry = { calendarViewModel.refresh() })
                }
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
                items(dayFiltered, key = { "${it.anime.uid}_${it.episode}_${it.airingAtSeconds}" }) { item ->
                    val entry = libraryMap[item.anime.uid]
                    val isWatching = entry?.status == LibraryStatus.WATCHING
                    val title = item.anime.title.preferred(settings.titleLanguage)
                    val timeStr = if (state.source == AnimeSource.JIKAN) {
                        "SCHEDULED"
                    } else {
                        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.airingAtSeconds * 1000L))
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.surface, RoundedCornerShape(2.dp))
                            .border(
                                1.dp,
                                if (isWatching) colors.accent else colors.line,
                                RoundedCornerShape(2.dp)
                            )
                            .clickable { appViewModel.navigateToDetail(item.anime.source, item.anime.id) }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (isWatching) {
                                Text(text = "●", style = type.microLabel, color = colors.accent)
                            }
                            Text(
                                text = timeStr,
                                style = type.h2,
                                color = if (isWatching) colors.accent else colors.ink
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
                            isPinnedOffline = entry != null,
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
                                color = colors.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOfNotNull(
                                    item.anime.format,
                                    item.anime.genres.take(2).joinToString(" / ").takeIf { it.isNotBlank() }
                                ).joinToString(" · "),
                                style = type.microLabel,
                                color = colors.inkDim,
                                maxLines = 1
                            )
                        }

                        TuiBtn(
                            label = if (entry != null) entry.status.shortLabel else "+",
                            onClick = { appViewModel.openQuickAdd(item.anime) },
                            variant = if (entry != null) TuiBtnVariant.SOLID else TuiBtnVariant.OUTLINE
                        )
                    }
                }
            }
        }
    }
}
