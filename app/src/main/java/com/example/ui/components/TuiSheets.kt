package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.model.Anime
import com.example.data.model.AnimeSource
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import com.example.ui.theme.TuiTheme

@Composable
fun QuickAddStatusSheet(
    anime: Anime,
    existingEntry: LibraryEntry?,
    onSelectStatus: (LibraryStatus) -> Unit,
    onRemove: () -> Unit,
    onOpenDetail: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val title = anime.title.preferred(TuiTheme.settings.titleLanguage)

    TuiBottomSheet(title = "QUICK LIST :: $title", onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LibraryStatus.entries.forEach { st ->
                val isSelected = existingEntry?.status == st
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isSelected) colors.ink else colors.bg,
                            RoundedCornerShape(2.dp)
                        )
                        .border(1.dp, if (isSelected) colors.ink else colors.line, RoundedCornerShape(2.dp))
                        .clickable {
                            onSelectStatus(st)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${if (isSelected) "●" else "○"} ${st.label}",
                        style = type.bodyCompact,
                        color = if (isSelected) colors.bg else colors.ink
                    )
                    if (isSelected) {
                        Text(
                            text = "CURRENT",
                            style = type.microLabel,
                            color = colors.accent
                        )
                    }
                }
            }

            TuiDottedDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TuiBtn(
                    label = "OPEN DETAIL",
                    onClick = {
                        onDismiss()
                        onOpenDetail()
                    },
                    variant = TuiBtnVariant.OUTLINE,
                    modifier = Modifier.weight(1f)
                )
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
            }
        }
    }
}

@Composable
fun SourceSwitcherSheet(
    currentSource: AnimeSource,
    serverHealth: Map<AnimeSource, Boolean?> = emptyMap(),
    onReping: () -> Unit = {},
    onSelectSource: (AnimeSource) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type

    TuiBottomSheet(title = "SELECT PRIMARY DATA SOURCE", onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AnimeSource.entries.forEach { src ->
                val active = src == currentSource
                val health = serverHealth[src]
                val healthLabel = when (health) {
                    true -> "[OK]"
                    false -> "[DEGRADED]"
                    null -> "[...]"
                }
                val healthColor = when (health) {
                    true -> colors.ok
                    false -> colors.err
                    null -> if (active) colors.bg.copy(alpha = 0.7f) else colors.inkDim
                }
                val desc = when (src) {
                    AnimeSource.ANILIST -> "GraphQL API • Rich metadata, airing schedules, colors"
                    AnimeSource.JIKAN -> "MyAnimeList v4 REST • MAL ranks, episodes, pictures"
                    AnimeSource.KITSU -> "JSON:API • Fast edge catalog & streaming links"
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (active) colors.ink else colors.bg, RoundedCornerShape(2.dp))
                        .border(1.dp, if (active) colors.ink else colors.line, RoundedCornerShape(2.dp))
                        .clickable {
                            onSelectSource(src)
                            onDismiss()
                        }
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "[${src.shortCode}] ${src.displayName}",
                            style = type.h2,
                            color = if (active) colors.bg else colors.ink
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = healthLabel,
                                style = type.microLabel,
                                color = healthColor
                            )
                            if (active) {
                                Text(
                                    text = "ACTIVE",
                                    style = type.microLabel,
                                    color = colors.accent
                                )
                            }
                        }
                    }
                    Text(
                        text = desc,
                        style = type.microLabel,
                        color = if (active) colors.bg.copy(alpha = 0.78f) else colors.inkDim
                    )
                }
            }

            TuiBtn(
                label = "RE-PING ALL SERVERS",
                onClick = onReping,
                variant = TuiBtnVariant.OUTLINE,
                modifier = Modifier.fillMaxWidth()
            )
        }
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.bg, RoundedCornerShape(2.dp))
                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            lines.forEach { line ->
                Text(text = line, style = type.bodyCompact, color = colors.ink)
            }
        }
    }
}
