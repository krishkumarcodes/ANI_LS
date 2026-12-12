package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.model.Anime
import com.example.data.model.AnimeSource
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import com.example.data.model.SourceHealthInfo
import com.example.data.model.SourceStatus
import com.example.ui.theme.TuiTheme
import kotlinx.coroutines.delay

@Composable
fun QuickAddStatusSheet(
    anime: Anime,
    existingEntry: LibraryEntry?,
    onSelectStatus: (LibraryStatus) -> Unit,
    onSetScore: (Int) -> Unit = {},
    onRemove: () -> Unit,
    onOpenDetail: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val title = anime.title.preferred(TuiTheme.settings.titleLanguage)
    val currentScore = existingEntry?.userScore ?: 0

    TuiBottomSheet(title = "QUICK LIST :: $title", onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LibraryStatus.entries.forEach { st ->
                val isSelected = existingEntry?.status == st
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                        .background(
                            if (isSelected) colors.selBg else colors.bg,
                            RoundedCornerShape(2.dp)
                        )
                        .border(
                            1.dp,
                            if (isSelected) colors.selBg else colors.line,
                            RoundedCornerShape(2.dp)
                        )
                        .clickable {
                            onSelectStatus(st)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${if (isSelected) "●" else "○"} ${st.label}",
                        style = type.bodyCompact,
                        color = if (isSelected) colors.selFg else colors.ink
                    )
                    if (isSelected) {
                        Text(
                            text = "CURRENT",
                            style = type.microLabel,
                            color = colors.selSub
                        )
                    }
                }
            }

            // Quick Score 1-10 row
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bg, RoundedCornerShape(2.dp))
                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "QUICK SCORE (TAP BAR)", style = type.microLabel, color = colors.inkDim)
                    Text(
                        text = if (currentScore > 0) "$currentScore / 10" else "UNRATED",
                        style = type.microLabel,
                        color = colors.accentText
                    )
                }
                TuiSegBar(
                    value = currentScore.toFloat(),
                    max = 10f,
                    segments = 10,
                    segmentHeight = 16.dp,
                    onSelectSegment = { seg ->
                        val nextScore = if (currentScore == seg) 0 else seg
                        if (existingEntry == null && nextScore > 0) {
                            onSelectStatus(LibraryStatus.PLAN_TO_WATCH)
                        }
                        onSetScore(nextScore)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (existingEntry != null) {
                    TuiBtn(
                        label = "REMOVE",
                        onClick = {
                            onRemove()
                            onDismiss()
                        },
                        variant = TuiBtnVariant.GHOST
                    )
                }
                TuiBtn(
                    label = "OPEN DETAIL",
                    onClick = {
                        onDismiss()
                        onOpenDetail()
                    },
                    variant = TuiBtnVariant.OUTLINE,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SourceSwitcherSheet(
    currentSource: AnimeSource,
    serverHealth: Map<AnimeSource, SourceHealthInfo> = emptyMap(),
    onReping: () -> Unit = {},
    onSelectSource: (AnimeSource) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    var pendingDegradedConfirm by remember { mutableStateOf<AnimeSource?>(null) }
    var isRepinging by remember { mutableStateOf(false) }

    val anyChecking = serverHealth.values.any { it.status == SourceStatus.CHECKING }
    LaunchedEffect(anyChecking, isRepinging) {
        if (isRepinging && !anyChecking) {
            delay(200L)
            isRepinging = false
        } else if (isRepinging) {
            delay(4500L)
            isRepinging = false
        }
    }

    val configs = com.example.data.api.ProviderRegistry.getPrimaryProviders()

    TuiBottomSheet(title = "SELECT PRIMARY DATA SOURCE", onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                configs.forEach { cfg ->
                val src = cfg.source ?: return@forEach
                val active = src == currentSource
                val info = serverHealth[src] ?: SourceHealthInfo(src, SourceStatus.CHECKING)
                val statusTag = when {
                    !cfg.enabled -> "[OFF]"
                    info.status == SourceStatus.CHECKING -> "[...]"
                    info.status == SourceStatus.OK -> "[OK]"
                    info.status == SourceStatus.SLOW -> "[SLOW]"
                    info.status == SourceStatus.DEGRADED -> "[DEGRADED]"
                    info.status == SourceStatus.DOWN -> "[DOWN]"
                    else -> "[...]"
                }
                val statusColor = when {
                    active -> colors.selSub
                    !cfg.enabled -> colors.inkDim
                    info.status == SourceStatus.OK -> colors.ok
                    info.status == SourceStatus.SLOW || info.status == SourceStatus.DEGRADED -> colors.warn
                    info.status == SourceStatus.DOWN -> colors.err
                    else -> colors.inkDim
                }
                val latencyStr = info.latencyMs?.let { "${it}ms" } ?: "—"
                val checkedStr = formatRelativeAge(info.lastCheckedMs)
                val desc = when (src) {
                    AnimeSource.ANILIST -> "GraphQL API • Rich metadata, airing schedules, colors"
                    AnimeSource.JIKAN -> "MyAnimeList v4 REST • MAL ranks, episodes, pictures"
                    AnimeSource.KITSU -> "JSON:API • Fast edge catalog & streaming links"
                    AnimeSource.SHIKIMORI -> "Shikimori REST • MAL-linked IDs, calendar, roles, genres"
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (active) colors.selBg else colors.bg, RoundedCornerShape(2.dp))
                        .border(
                            1.dp,
                            if (active) colors.selBg else colors.line.copy(alpha = if (cfg.enabled) 1f else 0.45f),
                            RoundedCornerShape(2.dp)
                        )
                        .clickable {
                            if (!cfg.enabled) {
                                // Selecting re-enables automatically via AppViewModel.setPrimarySource
                                onSelectSource(src)
                                onDismiss()
                            } else if (!active && (info.status == SourceStatus.DEGRADED || info.status == SourceStatus.DOWN)) {
                                pendingDegradedConfirm = src
                            } else {
                                onSelectSource(src)
                                onDismiss()
                            }
                        }
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "[${src.shortCode}] ${src.displayName}",
                            style = type.h2,
                            color = if (active) colors.selFg else if (cfg.enabled) colors.ink else colors.inkDim
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "$statusTag $latencyStr",
                                style = type.microLabel,
                                color = statusColor
                            )
                            if (active) {
                                Text(
                                    text = "ACTIVE",
                                    style = type.microLabel,
                                    color = colors.selSub
                                )
                            }
                        }
                    }

                    Text(
                        text = desc,
                        style = type.microLabel,
                        color = if (active) colors.selSub else colors.inkDim
                    )

                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        cfg.capabilities.forEach { cap ->
                            Text(
                                text = cap.badge,
                                style = type.microLabel,
                                color = if (active) colors.selFg else colors.inkDim,
                                modifier = Modifier
                                    .border(
                                        1.dp,
                                        if (active) colors.selSub.copy(alpha = 0.5f) else colors.line,
                                        RoundedCornerShape(1.dp)
                                    )
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CHECKED: $checkedStr",
                            style = type.microLabel,
                            color = if (active) colors.selSub else colors.inkDim
                        )
                        Text(
                            text = "QUOTA: ${info.quotaUsed}/${info.quotaLimit} RPM",
                            style = type.microLabel,
                            color = if (active) colors.selSub else colors.inkDim
                        )
                    }
                    TuiSegBar(
                        value = info.quotaUsed.toFloat(),
                        max = info.quotaLimit.coerceAtLeast(1).toFloat(),
                        segments = 15,
                        segmentHeight = 5.dp,
                        highlightCurrent = false
                    )
                }
            }
            }

            TuiDottedDivider()

            pendingDegradedConfirm?.let { warnSrc ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface2, RoundedCornerShape(2.dp))
                        .border(1.dp, colors.warn, RoundedCornerShape(2.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "WARN // ${warnSrc.displayName} REPORTED DEGRADED/DOWN",
                        style = type.microLabel,
                        color = colors.warn
                    )
                    Text(
                        text = "Requests will still attempt directly and roll over via the fallback chain if needed.",
                        style = type.bodyCompact,
                        color = colors.ink
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TuiBtn(
                            label = "CANCEL",
                            onClick = { pendingDegradedConfirm = null },
                            variant = TuiBtnVariant.OUTLINE,
                            modifier = Modifier.weight(1f)
                        )
                        TuiBtn(
                            label = "USE ANYWAY",
                            onClick = {
                                onSelectSource(warnSrc)
                                pendingDegradedConfirm = null
                                onDismiss()
                            },
                            variant = TuiBtnVariant.ACCENT,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            TuiBtn(
                label = if (isRepinging) "PINGING SERVERS" else "RE-PING ALL SERVERS",
                loading = isRepinging,
                onClick = {
                    isRepinging = true
                    onReping()
                },
                variant = TuiBtnVariant.OUTLINE,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun formatRelativeAge(tsMs: Long?): String {
    if (tsMs == null || tsMs <= 0L) return "NEVER"
    val diffSec = ((System.currentTimeMillis() - tsMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 10L -> "JUST NOW"
        diffSec < 60L -> "${diffSec}s AGO"
        diffSec < 3600L -> "${diffSec / 60L}m AGO"
        else -> "${diffSec / 3600L}h AGO"
    }
}

@Composable
fun CommandHelpSheet(
    lines: List<String>,
    onDismiss: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    TuiBottomSheet(title = "TERMINAL HELP", onDismiss = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.bg, RoundedCornerShape(2.dp))
                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                .padding(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                lines.forEach { line ->
                    Text(text = line, style = type.bodyCompact, color = colors.ink)
                }
            }
        }
    }
}
