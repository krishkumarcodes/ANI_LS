package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Anime
import com.example.data.model.LibraryEntry
import com.example.ui.theme.TuiTheme
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TuiAnimeGridCard(
    anime: Anime,
    libraryEntry: LibraryEntry?,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    compactColumns: Int = 2,
    showMyScoreInsteadOfPublic: Boolean = false
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val lang = TuiTheme.settings.titleLanguage
    val hapticsEnabled = TuiTheme.settings.hapticsEnabled
    val haptic = LocalHapticFeedback.current
    val title = anime.title.preferred(lang)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                }
            )
            .testTag("anime_card_${anime.uid}")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            TuiPosterImage(
                poster = anime.poster,
                targetWidthDp = if (compactColumns >= 3) 110 else 160,
                isPinnedOffline = libraryEntry != null,
                isAdult = anime.resolvedIsAdult,
                title = title,
                coverColorHex = anime.poster.color,
                showBorder = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.71f)
            )
            // Top-left score pill: in List mode, show MY ★ badge when rated; otherwise show public AVG score
            if (showMyScoreInsteadOfPublic) {
                if (libraryEntry != null && libraryEntry.userScore > 0) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .background(colors.selBg, RoundedCornerShape(1.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        PixelIcon(PixelIconType.STAR, tint = colors.selFg, size = 9.dp)
                        Text(
                            text = "${libraryEntry.userScore}",
                            style = type.microLabel,
                            color = colors.selFg
                        )
                    }
                }
            } else if (anime.score != null && !anime.score.isNaN()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .background(colors.bg.copy(alpha = 0.94f), RoundedCornerShape(1.dp))
                        .border(1.dp, colors.line, RoundedCornerShape(1.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f", anime.score),
                        style = type.microLabel,
                        color = colors.ink
                    )
                }
            }

            // Top-right status: AIRING dot+AIR
            if (anime.status?.contains("AIRING", ignoreCase = true) == true) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(colors.bg.copy(alpha = 0.94f), RoundedCornerShape(1.dp))
                        .border(1.dp, colors.accent, RoundedCornerShape(1.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "● AIR",
                        style = type.microLabel,
                        color = colors.accentText
                    )
                }
            }

            // Bottom-left 18+ badge when adult-flagged
            if (anime.resolvedIsAdult) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                        .background(colors.err, RoundedCornerShape(1.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "18+",
                        style = type.microLabel,
                        color = colors.bg
                    )
                }
            }

            // Bottom-right "in my list" badge: ✓ + status initial/short
            if (libraryEntry != null) {
                val badgeText = if (showMyScoreInsteadOfPublic) {
                    libraryEntry.status.shortLabel
                } else {
                    "✓ ${libraryEntry.status.shortLabel.take(1)}"
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .background(colors.accent, RoundedCornerShape(1.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badgeText,
                        style = type.microLabel,
                        color = colors.onAccent
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Fixed 2-line title container so every card in a row aligns identically
            Text(
                text = title,
                style = type.bodyCompact,
                color = colors.ink,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (showMyScoreInsteadOfPublic && libraryEntry != null) {
                val tot = libraryEntry.totalEpisodes
                val epLabel = "EP ${libraryEntry.episodesWatched.toString().padStart(2, '0')}/${tot?.toString()?.padStart(2, '0') ?: "?"}"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = epLabel,
                        style = type.microLabel,
                        color = colors.ink,
                        maxLines = 1
                    )
                    Text(
                        text = TuiFormatters.formatMediaType(libraryEntry.format),
                        style = type.microLabel,
                        color = colors.inkDim,
                        maxLines = 1
                    )
                }
                TuiSegBar(
                    value = libraryEntry.episodesWatched.toFloat(),
                    max = (tot ?: (libraryEntry.episodesWatched + 1)).coerceAtLeast(1).toFloat(),
                    segments = 10,
                    segmentHeight = 5.dp
                )
            } else {
                val meta = listOfNotNull(
                    anime.format?.let { TuiFormatters.formatMediaType(it) },
                    anime.year?.toString(),
                    TuiFormatters.formatEpisodes(anime.episodes)
                ).joinToString(" · ")
                Text(
                    text = meta,
                    style = type.microLabel,
                    color = colors.inkDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TuiAnimeListRow(
    anime: Anime,
    libraryEntry: LibraryEntry?,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    rankIndex: Int? = null
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val lang = TuiTheme.settings.titleLanguage
    val hapticsEnabled = TuiTheme.settings.hapticsEnabled
    val haptic = LocalHapticFeedback.current
    val title = anime.title.preferred(lang)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                }
            )
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (rankIndex != null) {
            Text(
                text = rankIndex.toString().padStart(2, '0'),
                style = type.displayMedium,
                color = colors.accentText,
                modifier = Modifier.width(38.dp)
            )
        }
        TuiPosterImage(
            poster = anime.poster,
            targetWidthDp = 48,
            isPinnedOffline = libraryEntry != null,
            isAdult = anime.resolvedIsAdult,
            title = title,
            coverColorHex = anime.poster.color,
            modifier = Modifier.size(width = 48.dp, height = 68.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = type.body,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (anime.resolvedIsAdult) {
                    Text(
                        text = "18+",
                        style = type.microLabel,
                        color = colors.bg,
                        modifier = Modifier
                            .background(colors.err, RoundedCornerShape(1.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
            val meta = listOfNotNull(
                anime.format?.let { TuiFormatters.formatMediaType(it) },
                anime.year?.toString(),
                TuiFormatters.formatEpisodes(anime.episodes)
            ).joinToString(" · ")
            Text(
                text = meta,
                style = type.microLabel,
                color = colors.inkDim,
                maxLines = 1
            )
            if (anime.score != null && !anime.score.isNaN()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "AVG ${String.format(Locale.US, "%.1f", anime.score)}",
                        style = type.microLabel,
                        color = colors.ink
                    )
                    TuiSegBar(
                        value = anime.score.toFloat(),
                        max = 10f,
                        segments = 10,
                        segmentHeight = 7.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        if (libraryEntry != null) {
            Box(
                modifier = Modifier
                    .background(colors.accent, RoundedCornerShape(1.dp))
                    .padding(horizontal = 5.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "✓ ${libraryEntry.status.shortLabel}",
                    style = type.microLabel,
                    color = colors.onAccent
                )
            }
        }
    }
}

@Composable
fun TuiAnimeTableHeader(modifier: Modifier = Modifier) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface2)
            .border(1.dp, colors.line)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("TITLE", style = type.microLabel, color = colors.inkDim, modifier = Modifier.weight(1f))
        Text("FMT", style = type.microLabel, color = colors.inkDim, modifier = Modifier.width(56.dp))
        Text("EP", style = type.microLabel, color = colors.inkDim, modifier = Modifier.width(44.dp))
        Text("AVG", style = type.microLabel, color = colors.inkDim, modifier = Modifier.width(36.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TuiAnimeTableRow(
    anime: Anime,
    libraryEntry: LibraryEntry?,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val lang = TuiTheme.settings.titleLanguage
    val hapticsEnabled = TuiTheme.settings.hapticsEnabled
    val haptic = LocalHapticFeedback.current
    val title = anime.title.preferred(lang)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                }
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = type.bodyCompact,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = TuiFormatters.formatMediaType(anime.format),
            style = type.microLabel,
            color = colors.inkDim,
            maxLines = 1,
            modifier = Modifier.width(56.dp)
        )
        Text(
            text = TuiFormatters.formatEpisodes(anime.episodes),
            style = type.microLabel,
            color = colors.inkDim,
            maxLines = 1,
            modifier = Modifier.width(44.dp)
        )
        Text(
            text = anime.score?.takeIf { !it.isNaN() }?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
            style = type.microLabel,
            color = if (libraryEntry != null) colors.accentText else colors.ink,
            maxLines = 1,
            modifier = Modifier.width(36.dp)
        )
    }
}
