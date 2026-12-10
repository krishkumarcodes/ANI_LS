package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import com.example.ui.components.TuiAsciiEmpty
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiFormatters
import com.example.ui.components.TuiKVTable
import com.example.ui.components.TuiPanel
import com.example.ui.components.TuiSegBar
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.AppViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private data class StatsDrillDown(
    val title: String,
    val subtitle: String? = null,
    val entries: List<LibraryEntry>
)

@Composable
fun StatsTabContent(appViewModel: AppViewModel) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    val entries by appViewModel.libraryEntries.collectAsStateWithLifecycle()
    val heatmap by appViewModel.activityHeatmap.collectAsStateWithLifecycle()

    var drillDown by remember { mutableStateOf<StatsDrillDown?>(null) }

    if (entries.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            TuiAsciiEmpty(
                title = "NO LIBRARY TELEMETRY",
                subtitle = "Add anime and track episodes to generate stats & heatmaps."
            )
        }
        return
    }

    val totalEntries = entries.size
    val totalEpisodes = entries.sumOf { it.episodesWatched }
    val totalMinutes = entries.sumOf { it.episodesWatched * (it.durationMin ?: 24) }
    val daysWatched = totalMinutes / 1440.0
    val scored = entries.filter { it.userScore > 0 }
    val meanScore = if (scored.isEmpty()) 0.0 else scored.map { it.userScore }.average()

    val completedCount = entries.count { it.status == LibraryStatus.COMPLETED }
    val planCount = entries.count { it.status == LibraryStatus.PLAN_TO_WATCH }
    val activeDenominator = (totalEntries - planCount).coerceAtLeast(1)
    val completionRate = (completedCount * 100) / activeDenominator

    val (currentStreak, longestStreak, avgEpPerDay30d) = remember(heatmap) {
        computeStreakAndVelocity(heatmap)
    }

    val scoreCounts = remember(entries) {
        (1..10).associateWith { s -> entries.count { it.userScore == s } }
    }
    val maxScoreBucket = (scoreCounts.values.maxOrNull() ?: 1).coerceAtLeast(1)

    val genreBreakdown = remember(entries) {
        val map = mutableMapOf<String, Int>()
        entries.forEach { e -> e.genres.forEach { g -> map[g] = (map[g] ?: 0) + 1 } }
        map.entries.sortedByDescending { it.value }.take(8)
    }
    val favGenre = genreBreakdown.firstOrNull()?.key ?: "—"

    val studioBreakdown = remember(entries) {
        val map = mutableMapOf<String, Int>()
        entries.forEach { e -> e.studios.forEach { s -> map[s] = (map[s] ?: 0) + 1 } }
        map.entries.sortedByDescending { it.value }.take(5)
    }
    val favStudio = studioBreakdown.firstOrNull()?.key ?: "—"

    val timeByGenreHours = remember(entries) {
        val map = mutableMapOf<String, Double>()
        entries.forEach { e ->
            val hrs = (e.episodesWatched * (e.durationMin ?: 24)) / 60.0
            if (hrs > 0) e.genres.forEach { g -> map[g] = (map[g] ?: 0.0) + hrs }
        }
        map.entries.sortedByDescending { it.value }.take(6)
    }

    val decadeBuckets = remember(entries) {
        listOf(
            "1980s" to 1980..1989,
            "1990s" to 1990..1999,
            "2000s" to 2000..2009,
            "2010s" to 2010..2019,
            "2020s" to 2020..2029
        ).map { (label, range) ->
            label to entries.filter { it.year in range }
        }.filter { it.second.isNotEmpty() }
    }

    val formatBreakdown = remember(entries) {
        entries.groupBy { TuiFormatters.formatMediaType(it.format) }
            .entries.sortedByDescending { it.value.size }
    }

    val topRated = remember(entries) {
        entries.filter { it.userScore > 0 }.sortedByDescending { it.userScore }.take(5)
    }

    val weeklyEpisodes = remember(heatmap) {
        computeWeeklyEpisodes(heatmap, weeks = 12)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. SUMMARY TELEMETRY
        item {
            TuiPanel(title = "SUMMARY TELEMETRY", heroBrackets = true) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TuiKVTable(
                        rows = listOf(
                            "TOTAL TITLES" to totalEntries.toString(),
                            "EPISODES WATCHED" to totalEpisodes.toString(),
                            "DAYS WATCHED" to String.format(Locale.US, "%.1f DAYS", daysWatched),
                            "MEAN SCORE (RATED ${scored.size}/$totalEntries)" to if (scored.isEmpty()) "—" else String.format(Locale.US, "%.2f / 10", meanScore),
                            "COMPLETION RATE" to "$completionRate%",
                            "AVG EP / DAY (30D)" to String.format(Locale.US, "%.2f", avgEpPerDay30d),
                            "STREAK (CUR / BEST)" to "${currentStreak}D / ${longestStreak}D",
                            "FAV GENRE / STUDIO" to "${favGenre.uppercase()} · ${favStudio.uppercase()}"
                        )
                    )
                    TuiDottedDivider()
                    Text(text = "STATUS SPLIT (TAP TO FILTER)", style = type.microLabel, color = colors.inkDim)

                    // Stacked Status Split Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .border(1.dp, colors.line, RoundedCornerShape(1.dp)),
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        val statusColors = mapOf(
                            LibraryStatus.WATCHING to colors.accent,
                            LibraryStatus.COMPLETED to colors.ok,
                            LibraryStatus.ON_HOLD to colors.warn,
                            LibraryStatus.DROPPED to colors.err,
                            LibraryStatus.PLAN_TO_WATCH to colors.inkDim.copy(alpha = 0.45f)
                        )
                        LibraryStatus.entries.forEach { st ->
                            val cnt = entries.count { it.status == st }
                            if (cnt > 0) {
                                Box(
                                    modifier = Modifier
                                        .weight(cnt.toFloat())
                                        .height(14.dp)
                                        .background(statusColors[st] ?: colors.ink)
                                        .clickable {
                                            drillDown = StatsDrillDown(
                                                title = "STATUS: ${st.label} ($cnt)",
                                                entries = entries.filter { it.status == st }
                                            )
                                        }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LibraryStatus.entries.forEach { st ->
                            val cnt = entries.count { it.status == st }
                            Text(
                                text = "${st.shortLabel}: $cnt",
                                style = type.microLabel,
                                color = colors.ink,
                                modifier = Modifier
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .clickable {
                                        drillDown = StatsDrillDown(
                                            title = "STATUS: ${st.label} ($cnt)",
                                            entries = entries.filter { it.status == st }
                                        )
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. SCORE DISTRIBUTION (TAP BAR)
        item {
            TuiPanel(title = "SCORE DISTRIBUTION (TAP BAR)") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    (1..10).forEach { s ->
                        val count = scoreCounts[s] ?: 0
                        val filledSegs = ((count.toFloat() / maxScoreBucket) * 10f).toInt()
                            .let { if (count > 0 && it == 0) 1 else it }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = count > 0) {
                                    drillDown = StatsDrillDown(
                                        title = "SCORE $s / 10 ($count TITLES)",
                                        entries = entries.filter { it.userScore == s }
                                    )
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Text(
                                text = count.toString(),
                                style = type.microLabel,
                                color = if (count > 0) colors.ink else colors.inkDim.copy(alpha = 0.4f)
                            )
                            Spacer(Modifier.height(3.dp))
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                for (row in 9 downTo 0) {
                                    val on = row < filledSegs
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .background(
                                                when {
                                                    on && row == filledSegs - 1 -> colors.accent
                                                    on -> colors.ink
                                                    else -> colors.line.copy(alpha = 0.25f)
                                                }
                                            )
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(text = s.toString(), style = type.microLabel, color = colors.inkDim)
                        }
                    }
                }
            }
        }

        // 3. ACTIVITY HEATMAP (7x12 SQUARE CELLS + WEEKDAY & MONTH LABELS + LEGEND + TAP INSPECT)
        item {
            TuiPanel(title = "ACTIVITY HEATMAP (LAST 12 WEEKS)") {
                val fmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
                val monthFmt = remember { SimpleDateFormat("MMM", Locale.US) }
                val today = remember { Calendar.getInstance() }
                val cols = 12
                val monthHeaders = remember(today.timeInMillis) {
                    (cols - 1 downTo 0).map { w ->
                        val c = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -(w * 7 + 6)) }
                        monthFmt.format(c.time).uppercase()
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Weekday labels
                        Column(
                            modifier = Modifier.padding(top = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            listOf("M", "", "W", "", "F", "", "S").forEach { lbl ->
                                Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                                    Text(text = lbl, style = type.microLabel, color = colors.inkDim)
                                }
                            }
                        }

                        var lastMonth = ""
                        for (idx in 0 until cols) {
                            val w = (cols - 1) - idx
                            val mLbl = monthHeaders[idx]
                            val showMonth = mLbl != lastMonth
                            if (showMonth) lastMonth = mLbl

                            Column(
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(modifier = Modifier.height(14.dp), contentAlignment = Alignment.CenterStart) {
                                    if (showMonth) {
                                        Text(text = mLbl, style = type.microLabel, color = colors.inkDim)
                                    }
                                }
                                for (d in 0 until 7) {
                                    val daysAgo = (w * 7) + (6 - d)
                                    val c = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
                                    val iso = fmt.format(c.time)
                                    val count = heatmap[iso] ?: 0
                                    val cellColor = when {
                                        count == 0 -> colors.surface2
                                        count == 1 -> colors.accent.copy(alpha = 0.35f)
                                        count in 2..3 -> colors.accent.copy(alpha = 0.68f)
                                        else -> colors.accent
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .background(cellColor, RoundedCornerShape(1.dp))
                                            .border(1.dp, colors.line.copy(alpha = 0.5f), RoundedCornerShape(1.dp))
                                            .clickable {
                                                drillDown = StatsDrillDown(
                                                    title = "ACTIVITY // $iso",
                                                    subtitle = if (count > 0) "$count EPISODE EVENTS LOGGED ON THIS DATE." else "NO EPISODES LOGGED ON THIS DATE.",
                                                    entries = emptyList()
                                                )
                                            }
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LESS  ░ ▒ ▓ █  MORE",
                            style = type.microLabel,
                            color = colors.inkDim
                        )
                    }
                }
            }
        }

        // 4. EPISODES PER WEEK (12W)
        item {
            val maxWeekEp = (weeklyEpisodes.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
            TuiPanel(title = "EPISODES PER WEEK (12W)") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    weeklyEpisodes.forEach { (wkLabel, cnt) ->
                        val hRatio = (cnt.toFloat() / maxWeekEp).coerceIn(0f, 1f)
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            if (cnt > 0) {
                                Text(text = cnt.toString(), style = type.microLabel, color = colors.ink)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height((48f * hRatio).coerceAtLeast(if (cnt > 0) 4f else 2f).dp)
                                    .background(if (cnt > 0) colors.accent else colors.line.copy(alpha = 0.35f))
                            )
                            Text(text = wkLabel, style = type.microLabel, color = colors.inkDim, maxLines = 1)
                        }
                    }
                }
            }
        }

        // 5. GENRE BREAKDOWN + TIME WATCHED BY GENRE (TAPPABLE)
        if (genreBreakdown.isNotEmpty()) {
            item {
                TuiPanel(title = "GENRE BREAKDOWN (TAP TO INSPECT)") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        genreBreakdown.forEach { (g, cnt) ->
                            val pct = (cnt * 100) / totalEntries.coerceAtLeast(1)
                            val hrs = timeByGenreHours.firstOrNull { it.key == g }?.value ?: 0.0
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        drillDown = StatsDrillDown(
                                            title = "GENRE: ${g.uppercase()} ($cnt)",
                                            entries = entries.filter { g in it.genres }
                                        )
                                    },
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = g.uppercase(), style = type.microLabel, color = colors.ink)
                                    Text(
                                        text = "$cnt ($pct%) · ${String.format(Locale.US, "%.1fh", hrs)}",
                                        style = type.microLabel,
                                        color = colors.inkDim
                                    )
                                }
                                TuiSegBar(
                                    value = cnt.toFloat(),
                                    max = totalEntries.toFloat(),
                                    segments = 16,
                                    segmentHeight = 8.dp
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. TOP STUDIOS (TAPPABLE)
        if (studioBreakdown.isNotEmpty()) {
            item {
                val maxStu = (studioBreakdown.maxOfOrNull { it.value } ?: 1).coerceAtLeast(1)
                TuiPanel(title = "TOP STUDIOS (TAP TO INSPECT)") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        studioBreakdown.forEach { (studio, cnt) ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        drillDown = StatsDrillDown(
                                            title = "STUDIO: ${studio.uppercase()} ($cnt)",
                                            entries = entries.filter { studio in it.studios }
                                        )
                                    },
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = studio.uppercase(), style = type.microLabel, color = colors.ink)
                                    Text(text = "$cnt TITLES", style = type.microLabel, color = colors.inkDim)
                                }
                                TuiSegBar(
                                    value = cnt.toFloat(),
                                    max = maxStu.toFloat(),
                                    segments = 14,
                                    segmentHeight = 7.dp
                                )
                            }
                        }
                    }
                }
            }
        }

        // 7. RELEASE DECADES (TAPPABLE)
        if (decadeBuckets.isNotEmpty()) {
            item {
                val maxDec = (decadeBuckets.maxOfOrNull { it.second.size } ?: 1).coerceAtLeast(1)
                TuiPanel(title = "RELEASE DECADES (TAP TO INSPECT)") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        decadeBuckets.forEach { (decade, matching) ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        drillDown = StatsDrillDown(
                                            title = "ERA: $decade (${matching.size})",
                                            entries = matching
                                        )
                                    },
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = decade, style = type.microLabel, color = colors.ink)
                                    Text(text = "${matching.size}", style = type.microLabel, color = colors.inkDim)
                                }
                                TuiSegBar(
                                    value = matching.size.toFloat(),
                                    max = maxDec.toFloat(),
                                    segments = 14,
                                    segmentHeight = 7.dp
                                )
                            }
                        }
                    }
                }
            }
        }

        // 8. FORMAT SPLIT (TAPPABLE)
        item {
            TuiPanel(title = "FORMAT SPLIT (TAP TO INSPECT)") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    formatBreakdown.forEach { (fmtName, matching) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    drillDown = StatsDrillDown(
                                        title = "FORMAT: $fmtName (${matching.size})",
                                        entries = matching
                                    )
                                }
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = fmtName, style = type.microLabel, color = colors.ink)
                            Text(text = "${matching.size}", style = type.bodyCompact, color = colors.accentText)
                        }
                    }
                }
            }
        }

        // 9. TOP RATED IN LIBRARY (TAPPABLE NATURAL TITLES)
        if (topRated.isNotEmpty()) {
            item {
                TuiPanel(title = "TOP RATED IN LIBRARY") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        topRated.forEachIndexed { idx, entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .clickable { appViewModel.navigateToDetail(entry.source, entry.id) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${(idx + 1).toString().padStart(2, '0')} // ${entry.displayTitle(settings.titleLanguage)}",
                                    style = type.bodyCompact,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${entry.userScore}/10",
                                    style = type.microLabel,
                                    color = colors.accentText
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    drillDown?.let { sheet ->
        TuiBottomSheet(title = sheet.title, onDismiss = { drillDown = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (sheet.subtitle != null) {
                    Text(text = sheet.subtitle, style = type.bodyCompact, color = colors.ink)
                }
                if (sheet.entries.isEmpty() && sheet.subtitle == null) {
                    Text(text = "NO MATCHING ENTRIES.", style = type.microLabel, color = colors.inkDim)
                } else {
                    sheet.entries.forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.bg, RoundedCornerShape(2.dp))
                                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                .clickable {
                                    drillDown = null
                                    appViewModel.navigateToDetail(entry.source, entry.id)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.displayTitle(settings.titleLanguage),
                                    style = type.bodyCompact,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${entry.status.shortLabel} · EP ${entry.episodesWatched}/${TuiFormatters.formatEpisodes(entry.totalEpisodes)}",
                                    style = type.microLabel,
                                    color = colors.inkDim
                                )
                            }
                            Text(
                                text = if (entry.userScore > 0) "★ ${entry.userScore}" else "OPEN →",
                                style = type.microLabel,
                                color = colors.accentText
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun computeStreakAndVelocity(heatmap: Map<String, Int>): Triple<Int, Int, Double> {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val today = Calendar.getInstance()

    // 30-day average
    var last30 = 0
    for (i in 0 until 30) {
        val c = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -i) }
        last30 += heatmap[fmt.format(c.time)] ?: 0
    }

    // Current streak
    val curCal = today.clone() as Calendar
    if ((heatmap[fmt.format(curCal.time)] ?: 0) == 0) {
        curCal.add(Calendar.DAY_OF_YEAR, -1)
    }
    var curStreak = 0
    while (curStreak < 365) {
        if ((heatmap[fmt.format(curCal.time)] ?: 0) > 0) {
            curStreak++
            curCal.add(Calendar.DAY_OF_YEAR, -1)
        } else break
    }

    // Longest streak over last 365 days
    var best = 0
    var run = 0
    for (i in 364 downTo 0) {
        val c = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -i) }
        if ((heatmap[fmt.format(c.time)] ?: 0) > 0) {
            run++
            if (run > best) best = run
        } else {
            run = 0
        }
    }
    return Triple(curStreak, best, last30 / 30.0)
}

private fun computeWeeklyEpisodes(heatmap: Map<String, Int>, weeks: Int): List<Pair<String, Int>> {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val today = Calendar.getInstance()
    return (weeks - 1 downTo 0).map { w ->
        var sum = 0
        for (d in 0 until 7) {
            val c = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -(w * 7 + d)) }
            sum += heatmap[fmt.format(c.time)] ?: 0
        }
        val label = if (w == 0) "NOW" else "-${w}W"
        label to sum
    }
}
