package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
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
    modifier: Modifier = Modifier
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
                targetWidthDp = 160,
                isPinnedOffline = libraryEntry != null,
                title = title,
                coverColorHex = anime.poster.color,
                showBorder = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.71f)
            )
            // Top-left score pill
            if (anime.score != null && !anime.score.isNaN()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .background(colors.bg.copy(alpha = 0.92f), RoundedCornerShape(1.dp))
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
            // Top-right status or library indicator
            if (libraryEntry != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(colors.accent, RoundedCornerShape(1.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = libraryEntry.status.shortLabel,
                        style = type.microLabel,
                        color = colors.onAccent
                    )
                }
            } else if (anime.status?.contains("AIRING", ignoreCase = true) == true) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(colors.bg.copy(alpha = 0.9f), RoundedCornerShape(1.dp))
                        .border(1.dp, colors.accent, RoundedCornerShape(1.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "● AIR",
                        style = type.microLabel,
                        color = colors.accent
                    )
                }
            }
        }

        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = type.bodyCompact,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                minLines = 2
            )
            val meta = listOfNotNull(
                anime.format?.uppercase(),
                anime.year?.toString(),
                anime.episodes?.let { "${it}EP" }
            ).joinToString(" · ")
            Text(
                text = meta.ifBlank { anime.source.shortCode },
                style = type.microLabel,
                color = colors.inkDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
                color = if (rankIndex <= 3) colors.accent else colors.inkDim,
                modifier = Modifier.width(38.dp)
            )
        }
        TuiPosterImage(
            poster = anime.poster,
            targetWidthDp = 48,
            isPinnedOffline = libraryEntry != null,
            title = title,
            coverColorHex = anime.poster.color,
            modifier = Modifier.size(width = 48.dp, height = 68.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = type.body,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOfNotNull(
                anime.format?.uppercase(),
                anime.year?.toString(),
                anime.episodes?.let { "$it EPS" }
            ).joinToString(" · ")
            Text(
                text = meta.ifBlank { anime.source.displayName },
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
                        text = String.format(Locale.US, "%.1f", anime.score),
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
                    text = libraryEntry.status.shortLabel,
                    style = type.microLabel,
                    color = colors.onAccent
                )
            }
        }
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
            text = anime.format?.take(4)?.uppercase() ?: "—",
            style = type.microLabel,
            color = colors.inkDim,
            modifier = Modifier.width(38.dp)
        )
        Text(
            text = anime.episodes?.toString()?.padStart(2, '0') ?: "??",
            style = type.microLabel,
            color = colors.inkDim,
            modifier = Modifier.width(28.dp)
        )
        Text(
            text = anime.score?.takeIf { !it.isNaN() }?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
            style = type.microLabel,
            color = if (libraryEntry != null) colors.accent else colors.ink,
            modifier = Modifier.width(32.dp)
        )
    }
}
