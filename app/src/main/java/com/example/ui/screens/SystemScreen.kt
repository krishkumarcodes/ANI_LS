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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.api.MockFailMode
import com.example.ui.components.AniLsLogoMark
import com.example.ui.components.PixelIdenticonAvatar
import com.example.ui.components.TuiAsciiEmpty
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiKVTable
import com.example.ui.components.TuiPanel
import com.example.ui.components.TuiTabs
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.AppViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SystemScreen(
    appViewModel: AppViewModel,
    initialTab: Int = 0,
    onTriggerExportJson: () -> Unit,
    onTriggerExportXml: () -> Unit,
    onTriggerImportJson: () -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            TuiTabs(
                tabs = listOf("STATS", "SETTINGS", "DEBUG", "ABOUT"),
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
            2 -> DebugTabContent(appViewModel = appViewModel)
            else -> AboutTabContent()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DebugTabContent(appViewModel: AppViewModel) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val net = TuiTheme.network
    val dataSaverActive = TuiTheme.isDataSaverActive
    val clipboard = LocalClipboardManager.current
    val logs by appViewModel.debugLogs.collectAsStateWithLifecycle()
    val stats by appViewModel.providerStats.collectAsStateWithLifecycle()
    val errors by appViewModel.appErrors.collectAsStateWithLifecycle()
    val sessionBytes by appViewModel.sessionBytesUsed.collectAsStateWithLifecycle()
    val mockFail by appViewModel.mockFailMode.collectAsStateWithLifecycle()
    val selfTestRunning by appViewModel.selfTestRunning.collectAsStateWithLifecycle()
    val selfTestReport by appViewModel.selfTestReport.collectAsStateWithLifecycle()
    val recovering by appViewModel.recovering.collectAsStateWithLifecycle()

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            val sessionMb = String.format(Locale.US, "%.2f MB", sessionBytes / (1024.0 * 1024.0))
            TuiPanel(title = "HTTP DEBUG // NETWORK STATE", heroBrackets = true) {
                TuiKVTable(
                    rows = listOf(
                        "CONNECTIVITY" to if (net.isOnline) (if (net.isWifi) "ONLINE (WIFI)" else "ONLINE (CELLULAR)") else "OFFLINE (ADVISORY)",
                        "DATA SAVER" to if (dataSaverActive) "ACTIVE" else "OFF",
                        "SESSION DATA USED" to sessionMb,
                        "REQUESTS IN BUFFER" to "${logs.size} / 100"
                    )
                )
                Spacer(Modifier.height(8.dp))
                TuiBtn(
                    label = "RUN SELF-TEST",
                    loading = selfTestRunning,
                    variant = TuiBtnVariant.ACCENT,
                    onClick = { appViewModel.runSelfTest() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("debug_self_test_btn")
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TuiBtn(
                        label = "PING SERVERS",
                        onClick = { appViewModel.repingSources() },
                        modifier = Modifier.weight(1f)
                    )
                    TuiBtn(
                        label = "RECOVER",
                        loading = recovering,
                        variant = TuiBtnVariant.SOLID,
                        onClick = { appViewModel.recoverConnectionAndCaches() },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("debug_recover_btn")
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TuiBtn(
                        label = "COPY REPORT",
                        onClick = {
                            val reportText = buildString {
                                appendLine("ANI_LS v${BuildConfig.VERSION_NAME} DEBUG REPORT")
                                appendLine("ONLINE=${net.isOnline} WIFI=${net.isWifi} SAVER=$dataSaverActive SESSION=$sessionMb")
                                selfTestReport?.let {
                                    appendLine()
                                    appendLine(it.toCopyableText())
                                }
                                if (stats.isNotEmpty()) {
                                    appendLine()
                                    appendLine("PROVIDER METRICS:")
                                    stats.forEach { (src, st) ->
                                        appendLine("  $src req=${st.requests} hit=${st.cacheHits} fail=${st.failures} retry=${st.retries} bytes=${st.bytes}")
                                    }
                                }
                                if (errors.isNotEmpty()) {
                                    appendLine()
                                    appendLine("RECENT ERRORS:")
                                    errors.take(10).forEach { appendLine("  > $it") }
                                }
                            }.trim()
                            clipboard.setText(AnnotatedString(reportText))
                            appViewModel.showToast("DIAGNOSTIC REPORT COPIED")
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("debug_copy_report_btn")
                    )
                    TuiBtn(
                        label = "CLEAR LOG",
                        onClick = { appViewModel.clearDebugLog() },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (selfTestRunning || selfTestReport != null) {
            item {
                val report = selfTestReport
                val passedCount = report?.checks?.count { it.passed } ?: 0
                val totalCount = report?.checks?.size ?: 0
                TuiPanel(title = "SELF-TEST DIAGNOSTICS ($passedCount / $totalCount PASS)") {
                    if (report == null || report.checks.isEmpty()) {
                        Text(
                            text = "EXECUTING UNCACHED REQUESTS TO ALL SOURCES…",
                            style = type.microLabel,
                            color = colors.accentText
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            report.checks.forEach { check ->
                                val stColor = if (check.passed) colors.ok else colors.err
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(colors.bg, RoundedCornerShape(2.dp))
                                        .border(1.dp, stColor.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "[${if (check.passed) "PASS" else "FAIL"}] ${check.label}",
                                            style = type.microLabel,
                                            color = stColor
                                        )
                                        Text(
                                            text = "HTTP ${check.httpCode} · ${check.durationMs}ms",
                                            style = type.microLabel,
                                            color = colors.ink
                                        )
                                    }
                                    Text(
                                        text = "BYTES: ${check.bytes}B · PARSED ITEMS: ${check.itemsCount}",
                                        style = type.microLabel,
                                        color = colors.inkDim
                                    )
                                    if (!check.errorNote.isNullOrBlank()) {
                                        Text(
                                            text = "NOTE: ${check.errorNote}",
                                            style = type.microLabel,
                                            color = if (check.passed) colors.inkDim else colors.err
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            TuiPanel(title = "MOCK_FAIL STRESS TEST HARNESS") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Inject artificial faults to verify fallback chains, retries & error boundaries:",
                        style = type.microLabel,
                        color = colors.inkDim
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MockFailMode.entries.forEach { mode ->
                            TuiChip(
                                label = mode.label,
                                selected = mockFail == mode,
                                onClick = { appViewModel.setMockFailMode(mode) }
                            )
                        }
                    }
                }
            }
        }

        item {
            TuiPanel(title = "PROVIDER METRICS (REQ / HIT / FAIL / RETRY / KB)") {
                if (stats.isEmpty()) {
                    Text(text = "NO TRAFFIC RECORDED YET.", style = type.microLabel, color = colors.inkDim)
                } else {
                    TuiKVTable(
                        rows = stats.entries.map { (src, st) ->
                            val kb = st.bytes / 1024L
                            src to "${st.requests} / ${st.cacheHits} / ${st.failures} / ${st.retries} / ${kb}KB"
                        }
                    )
                }
            }
        }

        if (errors.isNotEmpty()) {
            item {
                TuiPanel(title = "RECENT ERRORS & CRASH BREADCRUMBS (${errors.size})") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        errors.take(10).forEach { err ->
                            Text(
                                text = "> $err",
                                style = type.microLabel,
                                color = colors.err
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "LAST ${logs.size} REQUESTS (NEWEST FIRST)",
                style = type.microLabel,
                color = colors.inkDim
            )
        }

        if (logs.isEmpty()) {
            item {
                TuiAsciiEmpty(
                    title = "NO REQUESTS LOGGED",
                    subtitle = "Browse Home, Find, or Detail to inspect live HTTP timings and cache hits."
                )
            }
        } else {
            items(logs, key = { it.id }) { row ->
                val kb = String.format(Locale.US, "%.1fKB", row.bytes / 1024.0)
                val badge = if (row.cacheHit) "HIT" else "NET"
                val statusColor = when {
                    row.cacheHit -> colors.ok
                    row.status in 200..299 -> colors.ink
                    else -> colors.err
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface, RoundedCornerShape(2.dp))
                        .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "[${row.provider}] [$badge] HTTP ${row.status}",
                            style = type.microLabel,
                            color = statusColor
                        )
                        Text(
                            text = "${row.durationMs}ms · $kb${if (row.retries > 0) " · R${row.retries}" else ""}",
                            style = type.microLabel,
                            color = colors.inkDim
                        )
                    }
                    Text(
                        text = row.endpoint,
                        style = type.bodyCompact,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!row.note.isNullOrBlank()) {
                        Text(
                            text = "${timeFmt.format(Date(row.timestampMs))} // ${row.note}",
                            style = type.microLabel,
                            color = colors.err,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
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
                            Text(text = "ANI_LS v${BuildConfig.VERSION_NAME}", style = type.h1, color = colors.ink)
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

        // Anonymized Indie Maintainer Profile Card
        item {
            TuiPanel(title = "MAINTAINER // OPEN SOURCE", heroBrackets = true) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PixelIdenticonAvatar(
                            name = "krishkumarcodes",
                            preset = 0,
                            seed = 2026,
                            size = 52.dp
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(text = "@KRISHKUMARCODES", style = type.h1, color = colors.ink)
                            Text(
                                text = "INDIE OPEN-SOURCE MAINTAINER",
                                style = type.microLabel,
                                color = colors.accentText
                            )
                            Text(
                                text = "NATIVE KOTLIN // COMPOSE // TERMINAL UI",
                                style = type.microLabel,
                                color = colors.inkDim
                            )
                        }
                    }

                    TuiKVTable(
                        rows = listOf(
                            "HANDLE" to "@krishkumarcodes",
                            "CONTACT" to "krishkumarcodes@gmail.com",
                            "SOURCE" to "github.com/krishkumarcodes/ANI_LS",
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
                        text = "All metadata, posters, OP/ED themes, frame matches, schedules, and rankings are fetched directly from free public community APIs (no API keys, no login):",
                        style = type.bodyCompact,
                        color = colors.ink
                    )
                    listOf(
                        "AniList GraphQL API" to "https://anilist.co",
                        "MyAnimeList (via Jikan v4 REST)" to "https://jikan.moe",
                        "Kitsu JSON:API" to "https://kitsu.app",
                        "Shikimori REST API" to "https://shikimori.one",
                        "AnimeThemes API (OP/ED)" to "https://animethemes.moe",
                        "trace.moe (Frame Search)" to "https://trace.moe"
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
                            Text(text = "[ OPEN ↗ ]", style = type.microLabel, color = colors.accentText)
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
                            "APP LICENSE" to "MIT License © 2026 krishkumarcodes",
                            "TYPOGRAPHY" to "Doto, Geist Mono, DotGothic16, JetBrains/IBM/Space/Martian/Fragment/Silkscreen, Pixelify Sans, Tiny5, Jersey 10, Sixtyfour (SIL OFL 1.1)",
                            "STORAGE" to "100% On-Device (Room SQLite + DataStore)",
                            "PRIVACY" to "Zero Telemetry / No Login / No Backend"
                        )
                    )
                    TuiDottedDivider()
                    Text(
                        text = "NOT AFFILIATED WITH ANILIST, MYANIMELIST, KITSU, SHIKIMORI, ANIMETHEMES OR TRACE.MOE. NON-COMMERCIAL OPEN-SOURCE CLIENT.",
                        style = type.microLabel,
                        color = colors.inkDim
                    )
                }
            }
        }
    }
}
