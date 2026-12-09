package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AnimeSource
import com.example.data.model.AppFontOption
import com.example.data.model.AppThemeMode
import com.example.data.model.FontSizeScale
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import com.example.data.model.PosterFxMode
import com.example.data.model.TitleLanguage
import com.example.data.model.ViewMode
import com.example.ui.components.AniLsLogoMark
import com.example.ui.components.TuiAsciiEmpty
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiKVTable
import com.example.ui.components.TuiPanel
import com.example.ui.components.TuiSegBar
import com.example.ui.components.TuiTabs
import com.example.ui.theme.BlueprintTuiColors
import com.example.ui.theme.InkTuiColors
import com.example.ui.theme.PaperTuiColors
import com.example.ui.theme.TuiTheme
import com.example.ui.theme.toFontFamily
import com.example.ui.viewmodel.AppViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun SystemScreen(
    appViewModel: AppViewModel,
    initialTab: Int = 0,
    onTriggerExportJson: () -> Unit,
    onTriggerExportXml: () -> Unit,
    onTriggerImportJson: () -> Unit
) {
    val colors = TuiTheme.colors
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            TuiTabs(
                tabs = listOf("STATS", "SETTINGS", "ABOUT"),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it }
            )
        }

        when (selectedTab) {
            0 -> StatsTabContent(appViewModel = appViewModel)
            1 -> SettingsTabContent(
                appViewModel = appViewModel,
                onTriggerExportJson = onTriggerExportJson,
                onTriggerExportXml = onTriggerExportXml,
                onTriggerImportJson = onTriggerImportJson
            )
            else -> AboutTabContent()
        }
    }
}

@Composable
private fun StatsTabContent(appViewModel: AppViewModel) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    val entries by appViewModel.libraryEntries.collectAsStateWithLifecycle()
    val heatmap by appViewModel.activityHeatmap.collectAsStateWithLifecycle()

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

    val scoreCounts = remember(entries) {
        (1..10).associateWith { s -> entries.count { it.userScore == s } }
    }
    val maxScoreBucket = (scoreCounts.values.maxOrNull() ?: 1).coerceAtLeast(1)

    val genreBreakdown = remember(entries) {
        val map = mutableMapOf<String, Int>()
        entries.forEach { e -> e.genres.forEach { g -> map[g] = (map[g] ?: 0) + 1 } }
        map.entries.sortedByDescending { it.value }.take(8)
    }

    val formatBreakdown = remember(entries) {
        entries.groupBy { it.format ?: "UNKNOWN" }
            .mapValues { it.value.size }
            .entries.sortedByDescending { it.value }
    }

    val topRated = remember(entries) {
        entries.filter { it.userScore > 0 }.sortedByDescending { it.userScore }.take(5)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TuiPanel(title = "SUMMARY TELEMETRY", heroBrackets = true) {
                TuiKVTable(
                    rows = listOf(
                        "TOTAL TITLES" to totalEntries.toString(),
                        "EPISODES WATCHED" to totalEpisodes.toString(),
                        "DAYS WATCHED" to String.format(Locale.US, "%.1f DAYS", daysWatched),
                        "MEAN SCORE" to if (scored.isEmpty()) "—" else String.format(Locale.US, "%.2f / 10", meanScore),
                        "WATCHING" to entries.count { it.status == LibraryStatus.WATCHING }.toString(),
                        "COMPLETED" to entries.count { it.status == LibraryStatus.COMPLETED }.toString(),
                        "ON HOLD / DROPPED" to "${entries.count { it.status == LibraryStatus.ON_HOLD }} / ${entries.count { it.status == LibraryStatus.DROPPED }}",
                        "PLAN TO WATCH" to entries.count { it.status == LibraryStatus.PLAN_TO_WATCH }.toString()
                    )
                )
            }
        }

        // Score distribution histogram (equalizer-style segmented vertical bars)
        item {
            TuiPanel(title = "SCORE DISTRIBUTION (1–10)") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    (1..10).forEach { s ->
                        val count = scoreCounts[s] ?: 0
                        val filledSegs = ((count.toFloat() / maxScoreBucket) * 10f).toInt()
                            .let { if (count > 0 && it == 0) 1 else it }
                        Column(
                            modifier = Modifier.weight(1f),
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
                            Text(
                                text = s.toString(),
                                style = type.microLabel,
                                color = colors.inkDim
                            )
                        }
                    }
                }
            }
        }

        // Genre breakdown
        if (genreBreakdown.isNotEmpty()) {
            item {
                TuiPanel(title = "GENRE BREAKDOWN") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        genreBreakdown.forEach { (g, cnt) ->
                            val pct = (cnt * 100) / totalEntries.coerceAtLeast(1)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = g.uppercase(), style = type.microLabel, color = colors.ink)
                                    Text(text = "$cnt ($pct%)", style = type.microLabel, color = colors.inkDim)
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

        // Format split
        item {
            TuiPanel(title = "FORMAT SPLIT") {
                TuiKVTable(rows = formatBreakdown.map { it.key to it.value.toString() })
            }
        }

        // Activity heatmap (7 x 12 dot grid using ░▒▓█)
        item {
            TuiPanel(title = "ACTIVITY HEATMAP (LAST 12 WEEKS)") {
                val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val today = Calendar.getInstance()
                val cols = 12
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    for (w in (cols - 1) downTo 0) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            for (d in 0 until 7) {
                                val daysAgo = (w * 7) + (6 - d)
                                val c = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
                                val iso = fmt.format(c.time)
                                val count = heatmap[iso] ?: 0
                                val glyph = when {
                                    count == 0 -> "░"
                                    count == 1 -> "▒"
                                    count in 2..3 -> "▓"
                                    else -> "█"
                                }
                                Text(
                                    text = glyph,
                                    style = type.bodyCompact,
                                    color = if (count > 0) colors.accent else colors.inkDim.copy(alpha = 0.45f)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (topRated.isNotEmpty()) {
            item {
                TuiPanel(title = "TOP RATED IN LIBRARY") {
                    TuiKVTable(
                        rows = topRated.map {
                            it.displayTitle(settings.titleLanguage).take(26) to "${it.userScore}/10"
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsTabContent(
    appViewModel: AppViewModel,
    onTriggerExportJson: () -> Unit,
    onTriggerExportXml: () -> Unit,
    onTriggerImportJson: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    var adultConfirmOpen by remember { mutableStateOf(false) }
    var resetConfirmStep by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Theme Switcher with preview swatches
        item {
            TuiPanel(title = "THEME PALETTE") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        val active = settings.themeMode == mode
                        val swatch = when (mode) {
                            AppThemeMode.PAPER -> PaperTuiColors
                            AppThemeMode.INK -> InkTuiColors
                            AppThemeMode.BLUEPRINT -> BlueprintTuiColors
                            AppThemeMode.SYSTEM -> colors
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (active) colors.ink else colors.bg, RoundedCornerShape(2.dp))
                                .border(1.dp, if (active) colors.accent else colors.line, RoundedCornerShape(2.dp))
                                .clickable { appViewModel.setTheme(mode) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Box(Modifier.size(14.dp).background(swatch.bg).border(1.dp, colors.line))
                                    Box(Modifier.size(14.dp).background(swatch.ink))
                                    Box(Modifier.size(14.dp).background(swatch.accent))
                                }
                                Text(
                                    text = mode.label,
                                    style = type.bodyCompact,
                                    color = if (active) colors.bg else colors.ink
                                )
                            }
                            if (active) {
                                Text(text = "[ACTIVE]", style = type.microLabel, color = colors.accent)
                            }
                        }
                    }
                }
            }
        }

        // Font Menu with [OFL] tags & live preview
        item {
            TuiPanel(title = "FONT FAMILY") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppFontOption.entries.forEach { font ->
                        val active = settings.fontOption == font
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (active) colors.ink else colors.bg, RoundedCornerShape(2.dp))
                                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                .clickable { appViewModel.setFont(font) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${if (active) "▸ " else "  "}${font.displayName} ${font.licenseTag}${if (font.isDefault) " [DEFAULT]" else ""}",
                                style = type.bodyCompact.copy(fontFamily = font.toFontFamily()),
                                color = if (active) colors.bg else colors.ink
                            )
                            Text(
                                text = "Aa 01",
                                style = type.microLabel.copy(fontFamily = font.toFontFamily()),
                                color = if (active) colors.accent else colors.inkDim
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "FONT SIZE", style = type.microLabel, color = colors.inkDim)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FontSizeScale.entries.forEach { sc ->
                                TuiChip(
                                    label = sc.label,
                                    selected = settings.fontSizeScale == sc,
                                    onClick = { appViewModel.setFontSize(sc) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Data Source & Language
        item {
            val serverHealth by appViewModel.serverHealth.collectAsStateWithLifecycle()
            TuiPanel(title = "SOURCES & LANGUAGE") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "PRIMARY SOURCE", style = type.microLabel, color = colors.inkDim)
                        Text(
                            text = "[ RE-PING ]",
                            style = type.microLabel,
                            color = colors.accent,
                            modifier = Modifier.clickable { appViewModel.repingSources() }
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AnimeSource.entries.forEach { src ->
                            val healthTag = when (serverHealth[src]) {
                                true -> "OK"
                                false -> "ERR"
                                null -> "…"
                            }
                            TuiChip(
                                label = "${src.shortCode} // $healthTag",
                                selected = settings.primarySource == src,
                                onClick = { appViewModel.setPrimarySource(src) }
                            )
                        }
                    }

                    Text(text = "TITLE LANGUAGE", style = type.microLabel, color = colors.inkDim)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TitleLanguage.entries.forEach { lang ->
                            TuiChip(
                                label = lang.label,
                                selected = settings.titleLanguage == lang,
                                onClick = { appViewModel.setTitleLang(lang) }
                            )
                        }
                    }

                    SettingsToggleRow(
                        label = "FALLBACK CHAIN (AUTO NEXT SRC)",
                        enabled = settings.fallbackChain,
                        onToggle = { appViewModel.setFallbackChain(!settings.fallbackChain) }
                    )
                    SettingsToggleRow(
                        label = "SHOW ADULT CONTENT (18+)",
                        enabled = settings.showAdult,
                        onToggle = {
                            if (settings.showAdult) appViewModel.setShowAdult(false)
                            else adultConfirmOpen = true
                        }
                    )
                }
            }
        }

        // Visual FX & Haptics
        item {
            TuiPanel(title = "DISPLAY & TACTILE FX") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "POSTER FX", style = type.microLabel, color = colors.inkDim)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PosterFxMode.entries.forEach { fx ->
                                TuiChip(
                                    label = fx.label,
                                    selected = settings.posterFx == fx,
                                    onClick = { appViewModel.setPosterFx(fx) }
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "DEFAULT VIEW", style = type.microLabel, color = colors.inkDim)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ViewMode.entries.forEach { vm ->
                                TuiChip(
                                    label = vm.label,
                                    selected = settings.defaultViewMode == vm,
                                    onClick = { appViewModel.setDefaultViewMode(vm) }
                                )
                            }
                        }
                    }

                    SettingsToggleRow("FILM GRAIN OVERLAY", settings.grainEnabled) {
                        appViewModel.setGrain(!settings.grainEnabled)
                    }
                    SettingsToggleRow("SCANLINES (CRT)", settings.scanlinesEnabled) {
                        appViewModel.setScanlines(!settings.scanlinesEnabled)
                    }
                    SettingsToggleRow("TACTILE HAPTICS", settings.hapticsEnabled) {
                        appViewModel.setHaptics(!settings.hapticsEnabled)
                    }
                }
            }
        }

        // Storage, Export/Import & Reset
        item {
            TuiPanel(title = "DATA & STORAGE") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TuiBtn(label = "EXPORT JSON", onClick = onTriggerExportJson, modifier = Modifier.weight(1f))
                        TuiBtn(label = "EXPORT MAL XML", onClick = onTriggerExportXml, modifier = Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TuiBtn(label = "IMPORT JSON", onClick = onTriggerImportJson, modifier = Modifier.weight(1f))
                        TuiBtn(label = "CLEAR CACHE", onClick = { appViewModel.clearCache() }, modifier = Modifier.weight(1f))
                    }
                    TuiBtn(
                        label = "RESET ALL DATA",
                        onClick = { resetConfirmStep = 1 },
                        variant = TuiBtnVariant.OUTLINE,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    if (adultConfirmOpen) {
        TuiBottomSheet(title = "CONFIRM 18+ CONTENT", onDismiss = { adultConfirmOpen = false }) {
            Text(
                text = "Enable adult/18+ titles in search and browse results? You confirm you are of legal age.",
                style = type.body,
                color = colors.ink
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TuiBtn(label = "CANCEL", onClick = { adultConfirmOpen = false }, modifier = Modifier.weight(1f))
                TuiBtn(
                    label = "ENABLE 18+",
                    onClick = {
                        appViewModel.setShowAdult(true)
                        adultConfirmOpen = false
                    },
                    variant = TuiBtnVariant.ACCENT,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (resetConfirmStep > 0) {
        TuiBottomSheet(
            title = if (resetConfirmStep == 1) "RESET DATA // STEP 1/2" else "FINAL CONFIRMATION // STEP 2/2",
            onDismiss = { resetConfirmStep = 0 }
        ) {
            Text(
                text = if (resetConfirmStep == 1) {
                    "This will permanently delete your entire anime library, activity logs, cached API responses, and preferences."
                } else {
                    "Are you absolutely certain? Export JSON first if you want a backup."
                },
                style = type.body,
                color = colors.err
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TuiBtn(label = "CANCEL", onClick = { resetConfirmStep = 0 }, modifier = Modifier.weight(1f))
                TuiBtn(
                    label = if (resetConfirmStep == 1) "CONTINUE" else "WIPE EVERYTHING",
                    onClick = {
                        if (resetConfirmStep == 1) {
                            resetConfirmStep = 2
                        } else {
                            appViewModel.resetApp()
                            resetConfirmStep = 0
                        }
                    },
                    variant = TuiBtnVariant.ACCENT,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(label: String, enabled: Boolean, onToggle: () -> Unit) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.bg, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = type.microLabel, color = colors.ink)
        Text(
            text = if (enabled) "[ ON ]" else "[ OFF ]",
            style = type.microLabel,
            color = if (enabled) colors.accent else colors.inkDim
        )
    }
}

@Composable
private fun AboutTabContent() {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TuiPanel(title = "ANI_LS // TERMINAL ANIME INDEX", heroBrackets = true) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AniLsLogoMark(size = 52.dp, blinkCursor = true)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(text = "ANI_LS v${com.example.BuildConfig.VERSION_NAME}", style = type.h1, color = colors.ink)
                            Box(
                                modifier = Modifier
                                    .background(colors.accent, RoundedCornerShape(2.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(text = "STABLE", style = type.microLabel, color = colors.onAccent)
                            }
                        }
                        Text(
                            text = "OFFLINE-FIRST LOCAL ANIME LIST & DISCOVERY INSTRUMENT",
                            style = type.microLabel,
                            color = colors.inkDim
                        )
                    }
                }
            }
        }

        // Developer Profile Card
        item {
            TuiPanel(title = "DEVELOPER PROFILE", heroBrackets = true) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        coil.compose.AsyncImage(
                            model = "https://avatars.githubusercontent.com/u/300054279?v=4",
                            contentDescription = "Showden avatar",
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .size(54.dp)
                                .background(colors.surface2, RoundedCornerShape(2.dp))
                                .border(1.5.dp, colors.ink, RoundedCornerShape(2.dp))
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(text = "SHOWDEN", style = type.h1, color = colors.ink)
                            Text(text = "@krishkumarcodes", style = type.bodyCompact, color = colors.accent)
                            Text(
                                text = "B.Tech CSE | Frontend Dev",
                                style = type.microLabel,
                                color = colors.inkDim
                            )
                        }
                    }

                    TuiKVTable(
                        rows = listOf(
                            "MAINTAINER" to "Showden (krishkumarcodes)",
                            "EMAIL" to "krishkumarcodes@gmail.com",
                            "GITHUB" to "github.com/krishkumarcodes",
                            "LICENSE" to "MIT License (Open Source)"
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TuiBtn(
                            label = "GITHUB ↗",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/krishkumarcodes"))
                                    )
                                }
                            },
                            variant = TuiBtnVariant.SOLID,
                            modifier = Modifier.weight(1f)
                        )
                        TuiBtn(
                            label = "REPO ↗",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/krishkumarcodes/ANI_LS"))
                                    )
                                }
                            },
                            variant = TuiBtnVariant.OUTLINE,
                            modifier = Modifier.weight(1f)
                        )
                        TuiBtn(
                            label = "EMAIL ✉",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:krishkumarcodes@gmail.com"))
                                    )
                                }
                            },
                            variant = TuiBtnVariant.OUTLINE,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item {
            TuiPanel(title = "DATA SOURCES") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "All metadata, posters, schedules, and rankings are fetched directly from public community APIs:",
                        style = type.bodyCompact,
                        color = colors.ink
                    )
                    listOf(
                        "AniList GraphQL API" to "https://anilist.co",
                        "MyAnimeList (via Jikan v4 REST)" to "https://jikan.moe",
                        "Kitsu JSON:API" to "https://kitsu.app"
                    ).forEach { (name, url) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.bg, RoundedCornerShape(2.dp))
                                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                .clickable {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    }
                                }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = name, style = type.bodyCompact, color = colors.ink)
                            Text(text = "[ OPEN ↗ ]", style = type.microLabel, color = colors.accent)
                        }
                    }
                }
            }
        }

        item {
            TuiPanel(title = "LICENSES & DISCLAIMER") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TuiKVTable(
                        rows = listOf(
                            "APP LICENSE" to "MIT License © 2026 Showden",
                            "TYPOGRAPHY" to "Doto, Geist Mono, DotGothic16, JetBrains/IBM/Space/Martian/Fragment/Silkscreen (SIL OFL 1.1)",
                            "STORAGE" to "100% On-Device (Room SQLite + DataStore)",
                            "PRIVACY" to "Zero Telemetry / No Login / No Backend"
                        )
                    )
                    TuiDottedDivider()
                    Text(
                        text = "NOT AFFILIATED WITH ANILIST, MYANIMELIST OR KITSU. NON-COMMERCIAL OPEN-SOURCE CLIENT.",
                        style = type.microLabel,
                        color = colors.inkDim
                    )
                }
            }
        }
    }
}
