package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.Anime
import com.example.data.model.AnimeSource
import com.example.data.model.DetailSection
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import com.example.notifications.ReminderScheduler
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiErrorBanner
import com.example.ui.components.TuiKVTable
import com.example.ui.components.TuiPanel
import com.example.ui.components.TuiPosterImage
import com.example.ui.components.TuiSafeErrorCard
import com.example.ui.components.TuiSegBar
import com.example.ui.components.TuiSkeletonBlock
import com.example.ui.components.TuiStepper
import com.example.ui.components.parseHexColorOrNull
import com.example.ui.components.tuiCornerBrackets
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.AppViewModel
import com.example.ui.viewmodel.DetailViewModel
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    source: AnimeSource,
    animeId: String,
    appViewModel: AppViewModel,
    onBack: () -> Unit,
    detailViewModel: DetailViewModel = viewModel()
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    val dataSaverActive = TuiTheme.isDataSaverActive
    val context = LocalContext.current

    LaunchedEffect(source, animeId) {
        detailViewModel.load(source, animeId)
    }

    val state by detailViewModel.uiState.collectAsStateWithLifecycle()
    val entry by detailViewModel.libraryEntry.collectAsStateWithLifecycle()

    var synopsisExpanded by remember { mutableStateOf(false) }
    var statusSheetOpen by remember { mutableStateOf(false) }
    var removeConfirmOpen by remember { mutableStateOf(false) }
    var fullPosterOpen by remember { mutableStateOf(false) }
    var pendingIcsContent by remember { mutableStateOf<String?>(null) }

    val icsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/calendar")
    ) { uri ->
        val content = pendingIcsContent
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray())
                }
            }
            appViewModel.showToast("ICS CALENDAR FILE SAVED")
        }
        pendingIcsContent = null
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val nextEp = state.anime?.nextEpisode
        val title = state.anime?.title?.preferred(settings.titleLanguage).orEmpty()
        if (nextEp != null) {
            if (granted) {
                ReminderScheduler.scheduleLocalNotification(context, title, nextEp.episode, nextEp.airingAtSeconds)
                appViewModel.showToast("REMINDER SET FOR EP ${nextEp.episode.toString().padStart(2, '0')}")
            } else {
                pendingIcsContent = ReminderScheduler.generateIcsContent(title, nextEp.episode, nextEp.airingAtSeconds)
                icsLauncher.launch("anils_ep_${nextEp.episode}.ics")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top action bar: Back, Source badge, Share
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TuiBtn(label = "← BACK", onClick = onBack)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TuiChip(label = "SRC: ${source.shortCode}", selected = true)
                    state.anime?.let { a ->
                        TuiBtn(
                            label = "⇪ SHARE",
                            onClick = {
                                val title = a.title.preferred(settings.titleLanguage)
                                val url = a.externalLinks.firstOrNull()?.url ?: "https://anilist.co/anime/${a.id}"
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    this.type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "$title // $url")
                                }
                                context.startActivity(Intent.createChooser(intent, "Share Anime"))
                            }
                        )
                    }
                }
            }
        }

        if (state.error != null) {
            item {
                TuiErrorBanner(
                    message = state.error!!,
                    onRetry = { detailViewModel.load(source, animeId, forceRefresh = true) }
                )
            }
        }

        if (state.loading) {
            items(4) { TuiSkeletonBlock(height = 110.dp) }
            return@LazyColumn
        }

        val anime = state.anime ?: return@LazyColumn
        val mainTitle = anime.title.preferred(settings.titleLanguage)
        val altTitle = anime.title.secondary(settings.titleLanguage)

        // 1. HERO + TITLE BLOCK (skip banner download in Data Saver, tap poster for full HD viewer)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface, RoundedCornerShape(2.dp))
                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                    .tuiCornerBrackets(colors.ink)
            ) {
                Column {
                    if (!anime.banner.isNullOrBlank()) {
                        if (!dataSaverActive) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(110.dp)
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(anime.banner)
                                        .size(720, 220)
                                        .allowRgb565(true)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = "$mainTitle banner",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(colors.bg.copy(alpha = 0.42f))
                                )
                            }
                        } else {
                            val tintBg = parseHexColorOrNull(anime.poster.color)?.copy(alpha = 0.25f) ?: colors.surface2
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                                    .background(tintBg)
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = "BANNER SKIPPED // DATA SAVER",
                                    style = type.microLabel,
                                    color = colors.inkDim
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box {
                            TuiPosterImage(
                                poster = anime.poster,
                                targetWidthDp = 106,
                                allowExtraLarge = false,
                                isPinnedOffline = entry != null,
                                title = mainTitle,
                                coverColorHex = anime.poster.color,
                                modifier = Modifier
                                    .width(106.dp)
                                    .aspectRatio(0.71f)
                                    .tuiCornerBrackets(colors.accent, armLength = 6.dp)
                                    .clickable { fullPosterOpen = true }
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                                    .background(colors.bg.copy(alpha = 0.88f), RoundedCornerShape(1.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(1.dp))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text(text = "HD ⛶", style = type.microLabel, color = colors.ink)
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            val isAiring = anime.status.equals("AIRING", true)
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (isAiring) colors.accent else colors.surface2,
                                        RoundedCornerShape(1.dp)
                                    )
                                    .border(1.dp, colors.line, RoundedCornerShape(1.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (isAiring) "● AIRING" else (anime.status ?: "UNKNOWN"),
                                    style = type.microLabel,
                                    color = if (isAiring) colors.onAccent else colors.ink
                                )
                            }

                            Text(
                                text = mainTitle,
                                style = type.h1,
                                color = colors.ink
                            )

                            if (!altTitle.isNullOrBlank()) {
                                Text(
                                    text = altTitle,
                                    style = type.microLabel,
                                    color = colors.inkDim,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (!anime.title.native.isNullOrBlank()) {
                                Text(
                                    text = anime.title.native,
                                    style = type.nativeTitle,
                                    color = colors.inkDim
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. PRIMARY ACTIONS ROW
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TuiBtn(
                    label = if (entry != null) "${entry!!.status.label} ▾" else "+ ADD TO LIST",
                    onClick = { statusSheetOpen = true },
                    variant = if (entry != null) TuiBtnVariant.SOLID else TuiBtnVariant.ACCENT,
                    modifier = Modifier.weight(1f)
                )
                TuiBtn(
                    label = if (entry?.isFavorite == true) "♥ FAV" else "♡ FAV",
                    onClick = { appViewModel.toggleFavorite(anime) },
                    variant = if (entry?.isFavorite == true) TuiBtnVariant.ACCENT else TuiBtnVariant.OUTLINE
                )
                if (!anime.trailerUrl.isNullOrBlank()) {
                    TuiBtn(
                        label = "▶ TRAILER",
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(anime.trailerUrl)))
                            }
                        },
                        variant = TuiBtnVariant.OUTLINE
                    )
                }
            }
        }

        // 3. SCORE PANEL + LAZY CROSS-SOURCE SCORES
        item {
            TuiPanel(title = "SCORE // CROSS-SOURCE INDEX") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val safeScore = anime.score?.takeIf { !it.isNaN() }
                    Text(
                        text = safeScore?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                        style = type.display,
                        color = colors.ink
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        TuiSegBar(
                            value = (safeScore ?: 0.0).toFloat(),
                            max = 10f,
                            segments = 10,
                            segmentHeight = 10.dp
                        )
                        val nf = NumberFormat.getIntegerInstance()
                        Text(
                            text = "RANK #${anime.rank ?: "—"} / POP #${anime.popularity ?: "—"} / FAV ${anime.favorites?.let { nf.format(it) } ?: "—"}",
                            style = type.microLabel,
                            color = colors.inkDim
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                TuiDottedDivider()
                Spacer(Modifier.height(8.dp))

                val cs = state.crossScores
                if (!cs.requested && !cs.loading) {
                    TuiBtn(
                        label = "COMPARE SOURCES (AL / MAL / KT)",
                        onClick = { detailViewModel.loadCrossSourceScores() },
                        variant = TuiBtnVariant.OUTLINE,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CrossScoreRow("AL ", cs.anilistScore, cs.loading)
                        CrossScoreRow("MAL", cs.malScore, cs.loading)
                        CrossScoreRow("KT ", cs.kitsuScore, cs.loading)
                    }
                }
            }
        }

        // 4. NEXT EPISODE COUNTDOWN
        anime.nextEpisode?.let { nextEp ->
            item {
                val diff = nextEp.airingAtSeconds - (System.currentTimeMillis() / 1000L)
                val days = (diff / 86400).coerceAtLeast(0)
                val hrs = ((diff % 86400) / 3600).coerceAtLeast(0)
                val mins = ((diff % 3600) / 60).coerceAtLeast(0)
                val dateFmt = SimpleDateFormat("EEE HH:mm", Locale.getDefault())
                    .format(Date(nextEp.airingAtSeconds * 1000L)).uppercase()

                TuiPanel(title = "NEXT AIRING EPISODE") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "EP ${nextEp.episode.toString().padStart(2, '0')} // IN ${days}d ${hrs}h ${mins}m",
                                style = type.h2,
                                color = colors.accent
                            )
                            Text(
                                text = "LOCAL AIRING: $dateFmt",
                                style = type.microLabel,
                                color = colors.inkDim
                            )
                        }
                        TuiBtn(
                            label = "⏰ REMIND",
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        ReminderScheduler.scheduleLocalNotification(
                                            context, mainTitle, nextEp.episode, nextEp.airingAtSeconds
                                        )
                                        appViewModel.showToast("REMINDER SET FOR EP ${nextEp.episode}")
                                    } else {
                                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                } else {
                                    ReminderScheduler.scheduleLocalNotification(
                                        context, mainTitle, nextEp.episode, nextEp.airingAtSeconds
                                    )
                                    appViewModel.showToast("REMINDER SET FOR EP ${nextEp.episode}")
                                }
                            },
                            variant = TuiBtnVariant.OUTLINE
                        )
                    }
                }
            }
        }

        // 5. MY ENTRY (EDITABLE LIBRARY PANEL)
        entry?.let { libEntry ->
            item {
                MyEntryEditorPanel(
                    entry = libEntry,
                    onOpenStatusPicker = { statusSheetOpen = true },
                    onStepEpisode = { delta -> appViewModel.incrementEpisode(libEntry.uid, delta) },
                    onSetScore = { score -> appViewModel.updateScore(libEntry.uid, score) },
                    onUpdateFields = { updated ->
                        detailViewModel.updateEntry({ updated }, recordActivity = false)
                    },
                    onRequestRemove = { removeConfirmOpen = true }
                )
            }
        }

        // 6. INFO TABLE
        item {
            TuiPanel(title = "SPECIFICATIONS") {
                TuiKVTable(
                    rows = listOf(
                        "FORMAT" to (anime.format ?: "—"),
                        "EPISODES" to (anime.episodes?.toString() ?: "—"),
                        "DURATION" to (anime.durationMin?.let { "$it MIN" } ?: "—"),
                        "STATUS" to (anime.status ?: "—"),
                        "AIRED" to listOfNotNull(anime.startDate, anime.endDate).joinToString(" → ").ifBlank { "—" },
                        "SEASON" to listOfNotNull(anime.season, anime.year?.toString()).joinToString(" ").ifBlank { "—" },
                        "STUDIO" to anime.studios.joinToString(", ").ifBlank { "—" },
                        "SOURCE" to anime.source.displayName,
                        "RATING" to (anime.ageRating ?: "—")
                    )
                )
            }
        }

        // 7. SYNOPSIS
        if (!anime.synopsis.isNullOrBlank()) {
            item {
                TuiPanel(title = "SYNOPSIS") {
                    Text(
                        text = anime.synopsis,
                        style = type.body,
                        color = colors.ink,
                        maxLines = if (synopsisExpanded) Int.MAX_VALUE else 6,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (synopsisExpanded) "[ LESS ▴ ]" else "[ MORE ▾ ]",
                        style = type.microLabel,
                        color = colors.accent,
                        modifier = Modifier.clickable { synopsisExpanded = !synopsisExpanded }
                    )
                }
            }
        }

        // 8. GENRES
        if (anime.genres.isNotEmpty()) {
            item {
                TuiPanel(title = "GENRES") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        anime.genres.forEach { g ->
                            TuiChip(label = g, onClick = { appViewModel.navigateToFindWithGenre(g) })
                        }
                    }
                }
            }
        }

        // 9. LAZY EPISODES SECTION (for Jikan & Kitsu)
        if (anime.source == AnimeSource.JIKAN || anime.source == AnimeSource.KITSU || anime.episodeList.isNotEmpty()) {
            item {
                LazySectionWrapper(
                    title = "EPISODES (${anime.episodeList.size})",
                    section = DetailSection.EPISODES,
                    isLoaded = DetailSection.EPISODES in state.loadedSections,
                    isLoading = DetailSection.EPISODES in state.loadingSections,
                    error = state.sectionErrors[DetailSection.EPISODES],
                    hasData = anime.episodeList.isNotEmpty(),
                    emptyNote = "NO EPISODE LIST AVAILABLE.",
                    dataSaverActive = dataSaverActive,
                    onRequestLoad = { force -> detailViewModel.loadSection(DetailSection.EPISODES, force) }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val watchedSet = entry?.watchedEpisodes ?: emptySet()
                        val watchedCount = entry?.episodesWatched ?: 0
                        anime.episodeList.take(50).forEach { ep ->
                            val isChecked = ep.number in watchedSet || ep.number <= watchedCount
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .clickable { detailViewModel.toggleEpisodeWatched(ep.number) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (isChecked) "[x]" else "[ ]",
                                    style = type.bodyCompact,
                                    color = if (isChecked) colors.accent else colors.inkDim
                                )
                                Text(
                                    text = "EP ${ep.number.toString().padStart(2, '0')}",
                                    style = type.microLabel,
                                    color = colors.ink
                                )
                                Text(
                                    text = ep.title ?: "Untitled",
                                    style = type.bodyCompact,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!ep.airDate.isNullOrBlank()) {
                                    Text(
                                        text = ep.airDate,
                                        style = type.microLabel,
                                        color = colors.inkDim
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 10. LAZY CHARACTERS & VOICE ACTORS
        item {
            LazySectionWrapper(
                title = "CHARACTERS & VOICE ACTORS",
                section = DetailSection.CHARACTERS,
                isLoaded = DetailSection.CHARACTERS in state.loadedSections,
                isLoading = DetailSection.CHARACTERS in state.loadingSections,
                error = state.sectionErrors[DetailSection.CHARACTERS],
                hasData = anime.characters.isNotEmpty(),
                emptyNote = "NO CHARACTER CREDITS LISTED.",
                dataSaverActive = dataSaverActive,
                onRequestLoad = { force -> detailViewModel.loadSection(DetailSection.CHARACTERS, force) }
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(anime.characters) { ch ->
                        Column(
                            modifier = Modifier
                                .width(116.dp)
                                .background(colors.bg, RoundedCornerShape(2.dp))
                                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                .padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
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
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, colors.ink, CircleShape)
                            )
                            Text(
                                text = ch.name,
                                style = type.bodyCompact,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = ch.role,
                                style = type.microLabel,
                                color = colors.accent,
                                maxLines = 1
                            )
                            if (!ch.voiceActorName.isNullOrBlank()) {
                                Text(
                                    text = "CV: ${ch.voiceActorName}",
                                    style = type.microLabel,
                                    color = colors.inkDim,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 11. LAZY RELATIONS & RECOMMENDATIONS
        if (anime.source != AnimeSource.KITSU || anime.relations.isNotEmpty() || anime.recommendations.isNotEmpty()) {
            item {
                LazySectionWrapper(
                    title = "RELATIONS & RECOMMENDATIONS",
                    section = DetailSection.RELATIONS_RECS,
                    isLoaded = DetailSection.RELATIONS_RECS in state.loadedSections,
                    isLoading = DetailSection.RELATIONS_RECS in state.loadingSections,
                    error = state.sectionErrors[DetailSection.RELATIONS_RECS],
                    hasData = anime.relations.isNotEmpty() || anime.recommendations.isNotEmpty(),
                    emptyNote = "NO RELATED TITLES LISTED.",
                    dataSaverActive = dataSaverActive,
                    onRequestLoad = { force -> detailViewModel.loadSection(DetailSection.RELATIONS_RECS, force) }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (anime.relations.isNotEmpty()) {
                            Text(text = "RELATIONS", style = type.microLabel, color = colors.inkDim)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(anime.relations) { rel ->
                                    Column(
                                        modifier = Modifier
                                            .width(124.dp)
                                            .background(colors.bg, RoundedCornerShape(2.dp))
                                            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                            .clickable { appViewModel.navigateToDetail(rel.source, rel.id) }
                                            .padding(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = rel.relationType,
                                            style = type.microLabel,
                                            color = colors.accent,
                                            maxLines = 1
                                        )
                                        TuiPosterImage(
                                            url = rel.coverUrl,
                                            targetWidthDp = 124,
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
                                            .width(124.dp)
                                            .background(colors.bg, RoundedCornerShape(2.dp))
                                            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                            .clickable { appViewModel.navigateToDetail(rec.source, rec.id) }
                                            .padding(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        TuiPosterImage(
                                            url = rec.coverUrl,
                                            targetWidthDp = 124,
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
            }
        }

        // 12. PICTURES GALLERY (Jikan, skipped unless loaded on tap in Data Saver)
        if (anime.source == AnimeSource.JIKAN || anime.pictures.isNotEmpty()) {
            item {
                LazySectionWrapper(
                    title = "PICTURES GALLERY",
                    section = DetailSection.PICTURES,
                    isLoaded = DetailSection.PICTURES in state.loadedSections,
                    isLoading = DetailSection.PICTURES in state.loadingSections,
                    error = state.sectionErrors[DetailSection.PICTURES],
                    hasData = anime.pictures.isNotEmpty(),
                    emptyNote = "NO EXTRA PICTURES AVAILABLE.",
                    dataSaverActive = dataSaverActive,
                    onRequestLoad = { force -> detailViewModel.loadSection(DetailSection.PICTURES, force) }
                ) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(anime.pictures) { picUrl ->
                            TuiPosterImage(
                                url = picUrl,
                                targetWidthDp = 96,
                                title = mainTitle,
                                modifier = Modifier.size(width = 96.dp, height = 132.dp)
                            )
                        }
                    }
                }
            }
        }

        // 13. EXTERNAL LINKS
        if (anime.externalLinks.isNotEmpty()) {
            item {
                TuiPanel(title = "EXTERNAL LINKS") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        anime.externalLinks.forEach { link ->
                            TuiBtn(
                                label = link.site,
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)))
                                    }
                                },
                                variant = TuiBtnVariant.OUTLINE
                            )
                        }
                    }
                }
            }
        }
    }

    // FULL-SCREEN HD POSTER VIEWER (only loads extraLarge/original on explicit tap)
    if (fullPosterOpen && state.anime != null) {
        val a = state.anime!!
        Dialog(
            onDismissRequest = { fullPosterOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.bg.copy(alpha = 0.96f))
                    .clickable { fullPosterOpen = false }
                    .padding(18.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "POSTER // FULL VIEW",
                            style = type.h2,
                            color = colors.ink
                        )
                        TuiBtn(label = "CLOSE", onClick = { fullPosterOpen = false })
                    }
                    TuiPosterImage(
                        poster = a.poster,
                        targetWidthDp = 380,
                        allowExtraLarge = true,
                        isPinnedOffline = true,
                        title = a.title.preferred(settings.titleLanguage),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.71f)
                            .tuiCornerBrackets(colors.accent)
                    )
                }
            }
        }
    }

    if (statusSheetOpen && state.anime != null) {
        val a = state.anime!!
        com.example.ui.components.QuickAddStatusSheet(
            anime = a,
            existingEntry = entry,
            onSelectStatus = { st -> appViewModel.addOrUpdateStatus(a, st) },
            onRemove = { appViewModel.removeFromLibrary(a.uid) },
            onOpenDetail = {},
            onDismiss = { statusSheetOpen = false }
        )
    }

    if (removeConfirmOpen && entry != null) {
        TuiBottomSheet(title = "CONFIRM REMOVAL", onDismiss = { removeConfirmOpen = false }) {
            Text(
                text = "Remove ${entry!!.displayTitle(settings.titleLanguage)} from your library?",
                style = type.body,
                color = colors.ink
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TuiBtn(
                    label = "CANCEL",
                    onClick = { removeConfirmOpen = false },
                    modifier = Modifier.weight(1f)
                )
                TuiBtn(
                    label = "REMOVE",
                    onClick = {
                        appViewModel.removeFromLibrary(entry!!.uid)
                        removeConfirmOpen = false
                    },
                    variant = TuiBtnVariant.ACCENT,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun LazySectionWrapper(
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
        // Trigger lazy load when this LazyColumn item composes near the viewport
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

@Composable
private fun CrossScoreRow(label: String, score: Double?, loading: Boolean) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val safeScore = score?.takeIf { !it.isNaN() }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = type.microLabel,
            color = colors.inkDim,
            modifier = Modifier.width(34.dp)
        )
        Text(
            text = when {
                safeScore != null -> String.format(Locale.US, "%.1f", safeScore)
                loading -> "…"
                else -> "—"
            },
            style = type.bodyCompact,
            color = colors.ink,
            modifier = Modifier.width(34.dp)
        )
        TuiSegBar(
            value = (safeScore ?: 0.0).toFloat(),
            max = 10f,
            segments = 10,
            segmentHeight = 8.dp,
            highlightCurrent = safeScore != null,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MyEntryEditorPanel(
    entry: LibraryEntry,
    onOpenStatusPicker: () -> Unit,
    onStepEpisode: (Int) -> Unit,
    onSetScore: (Int) -> Unit,
    onUpdateFields: (LibraryEntry) -> Unit,
    onRequestRemove: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    var startDate by remember(entry.uid, entry.startDate) { mutableStateOf(entry.startDate) }
    var finishDate by remember(entry.uid, entry.finishDate) { mutableStateOf(entry.finishDate) }
    var notes by remember(entry.uid, entry.notes) { mutableStateOf(entry.notes) }

    TuiPanel(title = "MY ENTRY // LIBRARY RECORD", heroBrackets = true) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "STATUS", style = type.microLabel, color = colors.inkDim)
                TuiBtn(label = "${entry.status.label} ▾", onClick = onOpenStatusPicker)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "EPISODES", style = type.microLabel, color = colors.inkDim)
                TuiStepper(
                    current = entry.episodesWatched,
                    total = entry.totalEpisodes,
                    onDecrement = { onStepEpisode(-1) },
                    onIncrement = { onStepEpisode(1) }
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "MY SCORE (TAP BAR)", style = type.microLabel, color = colors.inkDim)
                    Text(
                        text = if (entry.userScore > 0) "${entry.userScore} / 10" else "UNRATED",
                        style = type.microLabel,
                        color = colors.accent
                    )
                }
                TuiSegBar(
                    value = entry.userScore.toFloat(),
                    max = 10f,
                    segments = 10,
                    segmentHeight = 18.dp,
                    onSelectSegment = { seg ->
                        onSetScore(if (entry.userScore == seg) 0 else seg)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "REWATCHES", style = type.microLabel, color = colors.inkDim)
                TuiStepper(
                    current = entry.rewatchCount,
                    total = null,
                    onDecrement = {
                        onUpdateFields(entry.copy(rewatchCount = (entry.rewatchCount - 1).coerceAtLeast(0)))
                    },
                    onIncrement = {
                        onUpdateFields(entry.copy(rewatchCount = entry.rewatchCount + 1))
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(text = "START DATE", style = type.microLabel, color = colors.inkDim)
                    BasicTextField(
                        value = startDate,
                        onValueChange = {
                            startDate = it
                            onUpdateFields(entry.copy(startDate = it))
                        },
                        singleLine = true,
                        textStyle = type.bodyCompact.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.accent),
                        decorationBox = { inner ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .padding(8.dp)
                            ) {
                                if (startDate.isEmpty()) Text("YYYY-MM-DD", style = type.microLabel, color = colors.inkDim)
                                inner()
                            }
                        }
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(text = "FINISH DATE", style = type.microLabel, color = colors.inkDim)
                    BasicTextField(
                        value = finishDate,
                        onValueChange = {
                            finishDate = it
                            onUpdateFields(entry.copy(finishDate = it))
                        },
                        singleLine = true,
                        textStyle = type.bodyCompact.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.accent),
                        decorationBox = { inner ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .padding(8.dp)
                            ) {
                                if (finishDate.isEmpty()) Text("YYYY-MM-DD", style = type.microLabel, color = colors.inkDim)
                                inner()
                            }
                        }
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(text = "NOTES (AUTO-SAVES)", style = type.microLabel, color = colors.inkDim)
                BasicTextField(
                    value = notes,
                    onValueChange = {
                        notes = it
                        onUpdateFields(entry.copy(notes = it))
                    },
                    textStyle = type.bodyCompact.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.accent),
                    decorationBox = { inner ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.bg, RoundedCornerShape(2.dp))
                                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                .padding(8.dp)
                        ) {
                            if (notes.isEmpty()) {
                                Text("Add personal thoughts or episode timestamps…", style = type.bodyCompact, color = colors.inkDim)
                            }
                            inner()
                        }
                    }
                )
            }

            TuiBtn(
                label = "REMOVE FROM LIST",
                onClick = onRequestRemove,
                variant = TuiBtnVariant.OUTLINE,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
