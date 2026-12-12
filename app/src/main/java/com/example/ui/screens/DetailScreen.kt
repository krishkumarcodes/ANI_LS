package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.draw.blur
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
import com.example.notifications.ReminderScheduler
import com.example.ui.components.PixelIcon
import com.example.ui.components.PixelIconType
import com.example.ui.components.QuickAddStatusSheet
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiErrorBanner
import com.example.ui.components.TuiFormatters
import com.example.ui.components.TuiKVTable
import com.example.ui.components.TuiPanel
import com.example.ui.components.TuiPosterImage
import com.example.ui.components.TuiSegBar
import com.example.ui.components.TuiSkeletonBlock
import com.example.ui.components.TuiStepper
import com.example.ui.components.TuiTabs
import com.example.ui.components.parseHexColorOrNull
import com.example.ui.components.tuiCornerBrackets
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.AppViewModel
import com.example.ui.viewmodel.DetailViewModel
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val STREAMING_SITES = setOf(
    "crunchyroll", "netflix", "hulu", "hidive", "amazon", "prime video",
    "disney", "disney+", "youtube", "bilibili", "muse", "ani-one", "funimation", "tubi"
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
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

    var selectedTab by remember(source, animeId) { mutableIntStateOf(0) }
    var synopsisExpanded by remember { mutableStateOf(false) }
    var showSpoilerTags by remember { mutableStateOf(false) }
    var statusSheetOpen by remember { mutableStateOf(false) }
    var sourceSheetOpen by remember { mutableStateOf(false) }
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

    val triggerRemind: () -> Unit = {
        val nextEp = state.anime?.nextEpisode
        val mainTitle = state.anime?.title?.preferred(settings.titleLanguage).orEmpty()
        if (nextEp != null) {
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
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top action bar: Back + tappable cross-source switcher + Share
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TuiBtn(label = "← BACK", minHeight = 36.dp, onClick = onBack)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TuiBtn(
                            label = if (state.switchingSource) "SWITCHING" else "SRC: ${source.shortCode} ▾",
                            loading = state.switchingSource,
                            minHeight = 36.dp,
                            variant = TuiBtnVariant.SOLID,
                            onClick = { sourceSheetOpen = true }
                        )
                        state.anime?.let { a ->
                            TuiBtn(
                                label = "⇪",
                                minHeight = 36.dp,
                                contentDescription = "Share anime",
                                onClick = {
                                    val title = a.title.preferred(settings.titleLanguage)
                                    val url = a.externalLinks.firstOrNull()?.url ?: when (a.source) {
                                        AnimeSource.ANILIST -> "https://anilist.co/anime/${a.id}"
                                        AnimeSource.JIKAN -> "https://myanimelist.net/anime/${a.id}"
                                        AnimeSource.KITSU -> "https://kitsu.app/anime/${a.id}"
                                        AnimeSource.SHIKIMORI -> "https://shikimori.one/animes/${a.id}"
                                    }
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
                        onRetry = { detailViewModel.load(source, animeId, forceRefresh = true) },
                        onSwitchSource = if (state.anime != null) { { sourceSheetOpen = true } } else null,
                        switchSourceLabel = "SWITCH SOURCE"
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

            // 1. HERO + TITLE BLOCK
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
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(
                                                if (anime.resolvedIsAdult && settings.blurExplicitPosters) Modifier.blur(18.dp)
                                                else Modifier
                                            )
                                    )
                                    val bannerBlurred = anime.resolvedIsAdult && settings.blurExplicitPosters
                                    val bannerOverlayAlpha = when {
                                        bannerBlurred && android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S -> 0.94f
                                        bannerBlurred -> 0.55f
                                        else -> 0.42f
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(colors.bg.copy(alpha = bannerOverlayAlpha))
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
                                    isAdult = anime.resolvedIsAdult,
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
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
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
                                            text = if (isAiring) "● AIRING" else TuiFormatters.formatStatus(anime.status),
                                            style = type.microLabel,
                                            color = if (isAiring) colors.onAccent else colors.ink
                                        )
                                    }
                                    if (anime.resolvedIsAdult) {
                                        Text(
                                            text = "18+",
                                            style = type.microLabel,
                                            color = colors.bg,
                                            modifier = Modifier
                                                .background(colors.err, RoundedCornerShape(1.dp))
                                                .padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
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

            // Sticky Tab Bar: OVERVIEW | EPISODES | CAST | STATS | RELATED
            stickyHeader {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.bg)
                        .padding(vertical = 2.dp)
                ) {
                    TuiTabs(
                        tabs = listOf("OVERVIEW", "EPISODES", "CAST", "STATS", "RELATED"),
                        selectedIndex = selectedTab,
                        onSelect = { selectedTab = it },
                        showKeyHints = false
                    )
                }
            }

            when (selectedTab) {
                0 -> {
                    // SCORE PANEL + LAZY CROSS-SOURCE SCORES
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
                                    val rankPart = anime.rank?.let { "RANK #$it" }
                                    val popPart = anime.popularity?.let { "POP #$it" }
                                    val favPart = anime.favorites?.let { "FAV ${nf.format(it)}" }
                                    val statsLine = listOfNotNull(rankPart, popPart, favPart).joinToString(" / ")
                                    if (statsLine.isNotBlank()) {
                                        Text(
                                            text = statsLine,
                                            style = type.microLabel,
                                            color = colors.inkDim
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            TuiDottedDivider()
                            Spacer(Modifier.height(8.dp))

                            val cs = state.crossScores
                            if (!cs.requested && !cs.loading) {
                                TuiBtn(
                                    label = "COMPARE SOURCES (AL / MAL / KT / SH)",
                                    onClick = { detailViewModel.loadCrossSourceScores() },
                                    variant = TuiBtnVariant.OUTLINE,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CrossScoreRow("AL ", cs.anilistScore, cs.loading)
                                    CrossScoreRow("MAL", cs.malScore, cs.loading)
                                    CrossScoreRow("KT ", cs.kitsuScore, cs.loading)
                                    CrossScoreRow("SH ", cs.shikimoriScore, cs.loading)
                                }
                            }
                        }
                    }

                    // NEXT EPISODE COUNTDOWN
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
                                            color = colors.accentText
                                        )
                                        Text(
                                            text = "LOCAL AIRING: $dateFmt",
                                            style = type.microLabel,
                                            color = colors.inkDim
                                        )
                                    }
                                    TuiBtn(
                                        label = "REMIND",
                                        leadingIcon = { tint -> PixelIcon(PixelIconType.CLOCK, tint = tint, size = 12.dp) },
                                        onClick = triggerRemind,
                                        variant = TuiBtnVariant.OUTLINE
                                    )
                                }
                            }
                        }
                    }

                    // MY ENTRY EDITOR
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

                    // SPECIFICATIONS (omitting null/blank rows and redundant RANK/RATING)
                    item {
                        val airedStr = listOfNotNull(anime.startDate, anime.endDate).joinToString(" → ")
                        val seasonStr = listOfNotNull(anime.season, anime.year?.toString()).joinToString(" ")
                        val studioStr = anime.studios.joinToString(", ")
                        val producerStr = anime.producers.joinToString(", ")
                        val licensedStr = anime.licensedBy.joinToString(", ")
                        val synStr = anime.synonyms.take(3).joinToString(" · ")

                        val rows = buildList {
                            anime.format?.takeIf { it.isNotBlank() }?.let { add("FORMAT" to TuiFormatters.formatMediaType(it)) }
                            anime.episodes?.let { add("EPISODES" to it.toString()) }
                            anime.durationMin?.let { add("DURATION" to "$it MIN") }
                            anime.status?.takeIf { it.isNotBlank() }?.let { add("STATUS" to TuiFormatters.formatStatus(it)) }
                            if (airedStr.isNotBlank()) add("AIRED" to airedStr)
                            if (seasonStr.isNotBlank()) add("SEASON" to seasonStr)
                            if (studioStr.isNotBlank()) add("STUDIO" to studioStr)
                            if (producerStr.isNotBlank()) add("PRODUCERS" to producerStr)
                            anime.sourceMaterial?.takeIf { it.isNotBlank() }?.let { add("SOURCE MATERIAL" to TuiFormatters.formatSourceMaterial(it)) }
                            anime.countryOfOrigin?.takeIf { it.isNotBlank() }?.let { add("COUNTRY" to it) }
                            if (licensedStr.isNotBlank()) add("LICENSED BY" to licensedStr)
                            if (synStr.isNotBlank()) add("SYNONYMS" to synStr)
                            add("API SOURCE" to anime.source.displayName)
                        }

                        TuiPanel(title = "SPECIFICATIONS") {
                            TuiKVTable(
                                rows = rows,
                                onRowClick = { key, _ ->
                                    if (key == "STUDIO" && anime.studios.isNotEmpty()) {
                                        appViewModel.navigateToFindWithStudio(anime.studios.first())
                                    }
                                }
                            )
                        }
                    }

                    // SYNOPSIS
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
                                    color = colors.accentText,
                                    modifier = Modifier.clickable { synopsisExpanded = !synopsisExpanded }
                                )
                            }
                        }
                    }

                    // GENRES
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

                    // TAGS WITH SPOILER TOGGLE
                    if (anime.tags.isNotEmpty()) {
                        val visibleTags = anime.tags.filter { showSpoilerTags || !it.isMediaSpoiler }.take(20)
                        val spoilerCount = anime.tags.count { it.isMediaSpoiler }
                        item {
                            TuiPanel(
                                title = "TAGS (${visibleTags.size})",
                                trailingHeader = if (spoilerCount > 0) {
                                    {
                                        Text(
                                            text = if (showSpoilerTags) "[ SPOILERS: SHOW ]" else "[ SPOILERS: HIDE ($spoilerCount) ]",
                                            style = type.microLabel,
                                            color = colors.accentText,
                                            modifier = Modifier.clickable { showSpoilerTags = !showSpoilerTags }
                                        )
                                    }
                                } else null
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    visibleTags.forEach { tag ->
                                        val label = if (tag.rank > 0) "${tag.name} ${tag.rank}%" else tag.name
                                        TuiChip(label = label, selected = tag.isMediaSpoiler)
                                    }
                                }
                            }
                        }
                    }

                    // STREAMING / WATCH ON + OTHER EXTERNAL LINKS
                    if (anime.externalLinks.isNotEmpty()) {
                        val streaming = anime.externalLinks.filter { link ->
                            STREAMING_SITES.any { s -> link.site.lowercase().contains(s) }
                        }
                        val otherLinks = anime.externalLinks.filterNot { it in streaming }

                        if (streaming.isNotEmpty()) {
                            item {
                                TuiPanel(title = "STREAMING / WATCH ON") {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        streaming.forEach { link ->
                                            TuiBtn(
                                                label = link.site,
                                                minHeight = 36.dp,
                                                variant = TuiBtnVariant.SOLID,
                                                onClick = {
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)))
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (otherLinks.isNotEmpty()) {
                            item {
                                TuiPanel(title = "EXTERNAL LINKS") {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        otherLinks.forEach { link ->
                                            TuiBtn(
                                                label = link.site,
                                                minHeight = 36.dp,
                                                variant = TuiBtnVariant.OUTLINE,
                                                onClick = {
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)))
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item {
                        DetailEpisodesTab(
                            anime = anime,
                            entry = entry,
                            state = state,
                            dataSaverActive = dataSaverActive,
                            onRequestLoad = { force -> detailViewModel.loadSection(DetailSection.EPISODES, force) },
                            onToggleEpisode = { epNum -> detailViewModel.toggleEpisodeWatched(epNum) },
                            onMarkUpTo = { epNum -> detailViewModel.markEpisodesUpTo(epNum) }
                        )
                    }
                }

                2 -> {
                    item {
                        DetailCastTab(
                            anime = anime,
                            state = state,
                            dataSaverActive = dataSaverActive,
                            onRequestLoad = { force -> detailViewModel.loadSection(DetailSection.CHARACTERS, force) }
                        )
                    }
                }

                3 -> {
                    item {
                        DetailStatsTab(
                            anime = anime,
                            state = state,
                            dataSaverActive = dataSaverActive,
                            onRequestStats = { force -> detailViewModel.loadSection(DetailSection.STATS, force) },
                            onRequestThemes = { force -> detailViewModel.loadSection(DetailSection.THEMES, force) }
                        )
                    }
                }

                else -> {
                    item {
                        DetailRelatedTab(
                            anime = anime,
                            state = state,
                            dataSaverActive = dataSaverActive,
                            onRequestRelated = { force -> detailViewModel.loadSection(DetailSection.RELATIONS_RECS, force) },
                            onRequestPictures = { force -> detailViewModel.loadSection(DetailSection.PICTURES, force) },
                            onOpenAnime = { src, id -> appViewModel.navigateToDetail(src, id) }
                        )
                    }
                }
            }
        }

        // STICKY BOTTOM ACTION BAR
        state.anime?.let { anime ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .border(1.dp, colors.line)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TuiBtn(
                    label = if (entry != null) "${entry!!.status.shortLabel} ▾" else "+ LIST",
                    onClick = { statusSheetOpen = true },
                    variant = if (entry != null) TuiBtnVariant.SOLID else TuiBtnVariant.ACCENT,
                    minHeight = 40.dp,
                    modifier = Modifier.weight(1f)
                )
                TuiBtn(
                    label = "FAV",
                    leadingIcon = { tint ->
                        PixelIcon(
                            type = if (entry?.isFavorite == true) PixelIconType.HEART_FILLED else PixelIconType.HEART,
                            tint = tint,
                            size = 13.dp
                        )
                    },
                    onClick = { appViewModel.toggleFavorite(anime) },
                    variant = if (entry?.isFavorite == true) TuiBtnVariant.ACCENT else TuiBtnVariant.OUTLINE,
                    minHeight = 40.dp
                )
                if (!anime.trailerUrl.isNullOrBlank()) {
                    TuiBtn(
                        label = "▶",
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(anime.trailerUrl)))
                            }
                        },
                        variant = TuiBtnVariant.OUTLINE,
                        minHeight = 40.dp,
                        contentDescription = "Watch trailer"
                    )
                }
                if (anime.nextEpisode != null) {
                    TuiBtn(
                        label = "",
                        leadingIcon = { tint -> PixelIcon(PixelIconType.CLOCK, tint = tint, size = 13.dp) },
                        bracketed = false,
                        onClick = triggerRemind,
                        variant = TuiBtnVariant.OUTLINE,
                        minHeight = 40.dp,
                        contentDescription = "Set episode reminder"
                    )
                }
                TuiBtn(
                    label = "⇪",
                    onClick = {
                        val title = anime.title.preferred(settings.titleLanguage)
                        val url = anime.externalLinks.firstOrNull()?.url ?: when (anime.source) {
                            AnimeSource.ANILIST -> "https://anilist.co/anime/${anime.id}"
                            AnimeSource.JIKAN -> "https://myanimelist.net/anime/${anime.id}"
                            AnimeSource.KITSU -> "https://kitsu.app/anime/${anime.id}"
                            AnimeSource.SHIKIMORI -> "https://shikimori.one/animes/${anime.id}"
                        }
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            this.type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "$title // $url")
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Anime"))
                    },
                    variant = TuiBtnVariant.OUTLINE,
                    minHeight = 40.dp,
                    contentDescription = "Share anime"
                )
            }
        }
    }

    // CROSS-SOURCE SWITCHER SHEET
    if (sourceSheetOpen && state.anime != null) {
        val currentAnime = state.anime!!
        TuiBottomSheet(title = "SWITCH METADATA SOURCE", onDismiss = { sourceSheetOpen = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "View this exact title on another provider:",
                    style = type.microLabel,
                    color = colors.inkDim
                )
                settings.providerOrder.distinct().forEach { targetSrc ->
                    val active = currentAnime.source == targetSrc
                    val enabledInSettings = settings.isProviderEnabled(targetSrc)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (active) colors.selBg else colors.bg, RoundedCornerShape(2.dp))
                            .border(1.dp, if (active) colors.selBg else colors.line, RoundedCornerShape(2.dp))
                            .clickable(enabled = !active && enabledInSettings) {
                                sourceSheetOpen = false
                                detailViewModel.switchDetailSource(
                                    targetSource = targetSrc,
                                    onNotFound = { msg -> appViewModel.showToast(msg) },
                                    onResolved = { resSrc, resId -> detailViewModel.load(resSrc, resId) }
                                )
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "[${targetSrc.shortCode}] ${targetSrc.displayName}",
                            style = type.bodyCompact,
                            color = when {
                                active -> colors.selFg
                                !enabledInSettings -> colors.inkDim
                                else -> colors.ink
                            }
                        )
                        Text(
                            text = when {
                                active -> "CURRENT"
                                !enabledInSettings -> "DISABLED"
                                else -> "OPEN →"
                            },
                            style = type.microLabel,
                            color = when {
                                active -> colors.selSub
                                !enabledInSettings -> colors.inkDim
                                else -> colors.accentText
                            }
                        )
                    }
                }
            }
        }
    }

    // FULL-SCREEN HD POSTER VIEWER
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
                        isAdult = a.resolvedIsAdult,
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
        QuickAddStatusSheet(
            anime = a,
            existingEntry = entry,
            onSelectStatus = { st -> appViewModel.addOrUpdateStatus(a, st) },
            onSetScore = { score -> appViewModel.updateScore(a.uid, score) },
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
                        color = colors.accentText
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
