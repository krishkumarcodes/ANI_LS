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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.Anime
import com.example.data.model.AnimeCharacter
import com.example.data.model.AnimeSource
import com.example.data.model.DetailSection
import com.example.data.model.LibraryEntry
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiPanel
import com.example.ui.components.TuiPosterImage
import com.example.ui.components.TuiSafeErrorCard
import com.example.ui.components.TuiSegBar
import com.example.ui.components.TuiSkeletonBlock
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.DetailUiState
import java.text.NumberFormat
import java.util.Locale

@Composable
fun DetailEpisodesTab(
    anime: Anime,
    entry: LibraryEntry?,
    state: DetailUiState,
    dataSaverActive: Boolean,
    onRequestLoad: (Boolean) -> Unit,
    onToggleEpisode: (Int) -> Unit,
    onMarkUpTo: (Int) -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    var visibleLimit by remember(anime.uid) { mutableIntStateOf(20) }

    LazySectionWrapper(
        title = "EPISODES (${anime.episodeList.size})",
        section = DetailSection.EPISODES,
        isLoaded = DetailSection.EPISODES in state.loadedSections,
        isLoading = DetailSection.EPISODES in state.loadingSections,
        error = state.sectionErrors[DetailSection.EPISODES],
        hasData = anime.episodeList.isNotEmpty(),
        emptyNote = "NO EPISODE LIST AVAILABLE FROM THIS SOURCE.",
        dataSaverActive = dataSaverActive,
        onRequestLoad = onRequestLoad
    ) {
        val watchedSet = entry?.watchedEpisodes ?: emptySet()
        val watchedCount = entry?.episodesWatched ?: 0
        val nextEpNum = anime.nextEpisode?.episode
        val shown = anime.episodeList.take(visibleLimit)

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            shown.forEach { ep ->
                val isChecked = ep.number in watchedSet || ep.number <= watchedCount
                val isUnaired = nextEpNum != null && ep.number >= nextEpNum
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.bg, RoundedCornerShape(2.dp))
                        .border(1.dp, if (isChecked) colors.accent else colors.line, RoundedCornerShape(2.dp))
                        .clickable { onToggleEpisode(ep.number) }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isChecked) "[x]" else "[ ]",
                        style = type.bodyCompact,
                        color = if (isChecked) colors.accentText else colors.inkDim
                    )
                    Text(
                        text = "EP ${ep.number.toString().padStart(2, '0')}",
                        style = type.microLabel,
                        color = if (isUnaired) colors.inkDim else colors.ink
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ep.title ?: "Untitled",
                            style = type.bodyCompact,
                            color = if (isUnaired) colors.inkDim else colors.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!ep.airDate.isNullOrBlank() || isUnaired) {
                            Text(
                                text = listOfNotNull(
                                    ep.airDate,
                                    if (isUnaired) "UNAIRED" else null
                                ).joinToString(" · "),
                                style = type.microLabel,
                                color = colors.inkDim
                            )
                        }
                    }
                    if (!isChecked && !isUnaired) {
                        Text(
                            text = "[ ≤ MARK ]",
                            style = type.microLabel,
                            color = colors.accentText,
                            modifier = Modifier
                                .clickable { onMarkUpTo(ep.number) }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (anime.episodeList.size > visibleLimit) {
                TuiBtn(
                    label = "SHOW MORE EPISODES (${anime.episodeList.size - visibleLimit} LEFT)",
                    onClick = { visibleLimit += 20 },
                    variant = TuiBtnVariant.OUTLINE,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailCastTab(
    anime: Anime,
    state: DetailUiState,
    dataSaverActive: Boolean,
    onRequestLoad: (Boolean) -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val context = LocalContext.current
    var selectedChar by remember { mutableStateOf<AnimeCharacter?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LazySectionWrapper(
            title = "CHARACTERS & VOICE ACTORS (${anime.characters.size})",
            section = DetailSection.CHARACTERS,
            isLoaded = DetailSection.CHARACTERS in state.loadedSections,
            isLoading = DetailSection.CHARACTERS in state.loadingSections,
            error = state.sectionErrors[DetailSection.CHARACTERS],
            hasData = anime.characters.isNotEmpty(),
            emptyNote = "NO CHARACTER CREDITS LISTED.",
            dataSaverActive = dataSaverActive,
            onRequestLoad = onRequestLoad
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                anime.characters.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { ch ->
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .clickable { selectedChar = ch }
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(ch.imageUrl)
                                        .size(112, 112)
                                        .allowRgb565(true)
                                        .build(),
                                    contentDescription = ch.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, colors.ink, CircleShape)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = ch.name,
                                        style = type.bodyCompact,
                                        color = colors.ink,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = ch.role,
                                        style = type.microLabel,
                                        color = colors.accentText,
                                        maxLines = 1
                                    )
                                    if (!ch.voiceActorName.isNullOrBlank()) {
                                        Text(
                                            text = ch.voiceActorName,
                                            style = type.microLabel,
                                            color = colors.inkDim,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        if (anime.staff.isNotEmpty()) {
            TuiPanel(title = "PRODUCTION STAFF (${anime.staff.size})") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    anime.staff.forEach { st ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.bg, RoundedCornerShape(2.dp))
                                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = st.name,
                                style = type.bodyCompact,
                                color = colors.ink,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = st.role.uppercase(),
                                style = type.microLabel,
                                color = colors.inkDim,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    selectedChar?.let { ch ->
        TuiBottomSheet(title = ch.name, onDismiss = { selectedChar = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = ch.imageUrl,
                        contentDescription = ch.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, colors.ink, CircleShape)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(text = ch.name, style = type.h2, color = colors.ink)
                        Text(text = "ROLE: ${ch.role}", style = type.microLabel, color = colors.accentText)
                        if (!ch.voiceActorName.isNullOrBlank()) {
                            Text(text = "VOICE ACTOR: ${ch.voiceActorName}", style = type.bodyCompact, color = colors.inkDim)
                        }
                    }
                }
                TuiDottedDivider()
                Text(
                    text = ch.description?.takeIf { it.isNotBlank() } ?: "No character bio returned by this source.",
                    style = type.bodyCompact,
                    color = colors.ink
                )
            }
        }
    }
}

@Composable
fun DetailStatsTab(
    anime: Anime,
    state: DetailUiState,
    dataSaverActive: Boolean,
    onRequestStats: (Boolean) -> Unit,
    onRequestThemes: (Boolean) -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val nf = remember { NumberFormat.getIntegerInstance() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LazySectionWrapper(
            title = "COMMUNITY STATISTICS & RANKINGS",
            section = DetailSection.STATS,
            isLoaded = DetailSection.STATS in state.loadedSections,
            isLoading = DetailSection.STATS in state.loadingSections,
            error = state.sectionErrors[DetailSection.STATS],
            hasData = anime.scoreDistribution.isNotEmpty() || anime.statusDistribution.isNotEmpty() || anime.rankings.isNotEmpty(),
            emptyNote = "NO DETAILED STATISTICS AVAILABLE FOR THIS TITLE.",
            dataSaverActive = dataSaverActive,
            onRequestLoad = onRequestStats
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (anime.rankings.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = "RANKINGS", style = type.microLabel, color = colors.inkDim)
                        anime.rankings.take(6).forEach { r ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(text = "#${r.rank} ${r.context.uppercase()}", style = type.microLabel, color = colors.ink)
                                Text(text = r.type.uppercase(), style = type.microLabel, color = colors.accentText)
                            }
                        }
                    }
                }

                if (anime.scoreDistribution.isNotEmpty()) {
                    val maxAmt = anime.scoreDistribution.maxOf { it.amount }.coerceAtLeast(1)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = "SCORE DISTRIBUTION", style = type.microLabel, color = colors.inkDim)
                        anime.scoreDistribution.sortedByDescending { it.score }.forEach { bin ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = bin.score.toString().padStart(3, ' '),
                                    style = type.microLabel,
                                    color = colors.ink,
                                    modifier = Modifier.width(34.dp)
                                )
                                Box(modifier = Modifier.weight(1f)) {
                                    TuiSegBar(
                                        value = bin.amount.toFloat(),
                                        max = maxAmt.toFloat(),
                                        segments = 14,
                                        segmentHeight = 8.dp
                                    )
                                }
                                Text(
                                    text = nf.format(bin.amount),
                                    style = type.microLabel,
                                    color = colors.inkDim,
                                    modifier = Modifier.width(58.dp)
                                )
                            }
                        }
                    }
                }

                if (anime.statusDistribution.isNotEmpty()) {
                    val totalAmt = anime.statusDistribution.sumOf { it.amount }.coerceAtLeast(1)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = "USER STATUS SPLIT", style = type.microLabel, color = colors.inkDim)
                        anime.statusDistribution.forEach { st ->
                            val pct = (st.amount * 100) / totalAmt
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = st.status.uppercase(),
                                    style = type.microLabel,
                                    color = colors.ink,
                                    modifier = Modifier.width(86.dp),
                                    maxLines = 1
                                )
                                Box(modifier = Modifier.weight(1f)) {
                                    TuiSegBar(
                                        value = st.amount.toFloat(),
                                        max = totalAmt.toFloat(),
                                        segments = 14,
                                        segmentHeight = 8.dp
                                    )
                                }
                                Text(
                                    text = "$pct%",
                                    style = type.microLabel,
                                    color = colors.inkDim,
                                    modifier = Modifier.width(36.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        LazySectionWrapper(
            title = "OP / ED SOUNDTRACK THEMES",
            section = DetailSection.THEMES,
            isLoaded = DetailSection.THEMES in state.loadedSections,
            isLoading = DetailSection.THEMES in state.loadingSections,
            error = state.sectionErrors[DetailSection.THEMES],
            hasData = anime.themes != null && (
                anime.themes.richItems.isNotEmpty() ||
                    anime.themes.openings.isNotEmpty() ||
                    anime.themes.endings.isNotEmpty()
                ),
            emptyNote = "NO OPENING / ENDING THEMES LISTED.",
            dataSaverActive = dataSaverActive,
            onRequestLoad = onRequestThemes
        ) {
            val themes = anime.themes!!
            val ctx = LocalContext.current
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (themes.richItems.isNotEmpty()) {
                    themes.richItems.forEach { item ->
                        val titleLine = "${item.slot} \"${item.title}\"" +
                            (item.artist?.takeIf { it.isNotBlank() }?.let { " - $it" } ?: "")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.bg, RoundedCornerShape(2.dp))
                                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = titleLine,
                                style = type.bodyCompact,
                                color = colors.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            val linkUrl = item.openUrl ?: themes.animeThemesSlug?.let { "https://animethemes.moe/anime/$it" }
                            if (!linkUrl.isNullOrBlank()) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "[ OPEN ↗ ]",
                                    style = type.microLabel,
                                    color = colors.accentText,
                                    modifier = Modifier
                                        .clickable {
                                            runCatching {
                                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(linkUrl)))
                                            }
                                        }
                                        .padding(4.dp)
                                )
                            }
                        }
                    }
                } else {
                    if (themes.openings.isNotEmpty()) {
                        Text(text = "OPENINGS", style = type.microLabel, color = colors.accentText)
                        themes.openings.forEach { op ->
                            Text(text = "• $op", style = type.bodyCompact, color = colors.ink)
                        }
                    }
                    if (themes.endings.isNotEmpty()) {
                        Text(text = "ENDINGS", style = type.microLabel, color = colors.accentText)
                        themes.endings.forEach { ed ->
                            Text(text = "• $ed", style = type.bodyCompact, color = colors.ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DetailRelatedTab(
    anime: Anime,
    state: DetailUiState,
    dataSaverActive: Boolean,
    onRequestRelated: (Boolean) -> Unit,
    onRequestPictures: (Boolean) -> Unit,
    onOpenAnime: (AnimeSource, String) -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LazySectionWrapper(
            title = "RELATIONS & RECOMMENDATIONS",
            section = DetailSection.RELATIONS_RECS,
            isLoaded = DetailSection.RELATIONS_RECS in state.loadedSections,
            isLoading = DetailSection.RELATIONS_RECS in state.loadingSections,
            error = state.sectionErrors[DetailSection.RELATIONS_RECS],
            hasData = anime.relations.isNotEmpty() || anime.recommendations.isNotEmpty(),
            emptyNote = "NO RELATED TITLES LISTED.",
            dataSaverActive = dataSaverActive,
            onRequestLoad = onRequestRelated
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (anime.relations.isNotEmpty()) {
                    Text(text = "RELATIONS", style = type.microLabel, color = colors.inkDim)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(anime.relations) { rel ->
                            Column(
                                modifier = Modifier
                                    .width(126.dp)
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .clickable { onOpenAnime(rel.source, rel.id) }
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = rel.relationType,
                                    style = type.microLabel,
                                    color = colors.accentText,
                                    maxLines = 1
                                )
                                TuiPosterImage(
                                    url = rel.coverUrl,
                                    targetWidthDp = 126,
                                    isAdult = rel.isAdult,
                                    title = rel.title,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.75f)
                                )
                                Text(
                                    text = rel.title,
                                    style = type.bodyCompact,
                                    color = colors.ink,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (anime.recommendations.isNotEmpty()) {
                    Text(text = "RECOMMENDATIONS", style = type.microLabel, color = colors.inkDim)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(anime.recommendations) { rec ->
                            Column(
                                modifier = Modifier
                                    .width(126.dp)
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .clickable { onOpenAnime(rec.source, rec.id) }
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                TuiPosterImage(
                                    url = rec.coverUrl,
                                    targetWidthDp = 126,
                                    isAdult = rec.isAdult,
                                    title = rec.title,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.75f)
                                )
                                Text(
                                    text = rec.title,
                                    style = type.bodyCompact,
                                    color = colors.ink,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        if (anime.source == AnimeSource.JIKAN || anime.pictures.isNotEmpty()) {
            LazySectionWrapper(
                title = "PICTURES GALLERY",
                section = DetailSection.PICTURES,
                isLoaded = DetailSection.PICTURES in state.loadedSections,
                isLoading = DetailSection.PICTURES in state.loadingSections,
                error = state.sectionErrors[DetailSection.PICTURES],
                hasData = anime.pictures.isNotEmpty(),
                emptyNote = "NO EXTRA PICTURES AVAILABLE.",
                dataSaverActive = dataSaverActive,
                onRequestLoad = onRequestPictures
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(anime.pictures) { picUrl ->
                        TuiPosterImage(
                            url = picUrl,
                            targetWidthDp = 96,
                            isAdult = anime.resolvedIsAdult,
                            title = anime.title.romaji ?: "Picture",
                            modifier = Modifier.size(width = 96.dp, height = 132.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LazySectionWrapper(
    title: String,
    section: DetailSection,
    isLoaded: Boolean,
    isLoading: Boolean,
    error: String?,
    hasData: Boolean,
    emptyNote: String,
    dataSaverActive: Boolean,
    onRequestLoad: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    val type = TuiTheme.type
    val colors = TuiTheme.colors

    if (!isLoaded && !isLoading && error == null && !hasData && !dataSaverActive) {
        LaunchedEffect(section) {
            onRequestLoad(false)
        }
    }

    TuiPanel(title = title) {
        when {
            error != null -> TuiSafeErrorCard(
                panelTitle = title,
                message = error,
                onRetry = { onRequestLoad(true) }
            )
            isLoading -> TuiSkeletonBlock(height = 92.dp)
            !isLoaded && !hasData -> TuiBtn(
                label = if (dataSaverActive) "LOAD $title (DATA SAVER)" else "LOAD $title",
                onClick = { onRequestLoad(false) },
                variant = TuiBtnVariant.OUTLINE,
                modifier = Modifier.fillMaxWidth()
            )
            !hasData -> Text(text = emptyNote, style = type.microLabel, color = colors.inkDim)
            else -> content()
        }
    }
}
