package com.example.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AiringScheduleItem
import com.example.data.model.HomeSectionConfig
import com.example.data.model.HomeSectionId
import com.example.data.model.LibraryEntry
import com.example.data.model.LibraryStatus
import com.example.ui.components.PixelIcon
import com.example.ui.components.PixelIconType
import com.example.ui.components.PixelIdenticonAvatar
import com.example.ui.components.RankSystem
import com.example.ui.components.TuiAnimeGridCard
import com.example.ui.components.TuiAnimeListRow
import com.example.ui.components.TuiAsciiEmpty
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiErrorBanner
import com.example.ui.components.TuiFormatters
import com.example.ui.components.TuiPanel
import com.example.ui.components.TuiPosterImage
import com.example.ui.components.TuiSegBar
import com.example.ui.components.TuiSkeletonBlock
import com.example.ui.components.rememberReducedMotion
import com.example.ui.components.tuiCornerBrackets
import com.example.ui.theme.TuiTheme
import com.example.ui.theme.toFontFamily
import com.example.ui.viewmodel.AppViewModel
import com.example.ui.viewmodel.HomeViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val SPOTLIGHT_GENRES = listOf(
    "Action", "Fantasy", "Sci-Fi", "Drama", "Comedy", "Mystery", "Romance", "Thriller"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    appViewModel: AppViewModel,
    homeViewModel: HomeViewModel = viewModel()
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    val state by homeViewModel.uiState.collectAsStateWithLifecycle()
    val bootState by appViewModel.bootState.collectAsStateWithLifecycle()
    val libraryEntries by appViewModel.libraryEntries.collectAsStateWithLifecycle()
    val libraryMap by appViewModel.libraryMap.collectAsStateWithLifecycle()
    val activityHeatmap by appViewModel.activityHeatmap.collectAsStateWithLifecycle()

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            nowMs = System.currentTimeMillis()
            while (true) {
                delay(30_000L)
                nowMs = System.currentTimeMillis()
            }
        }
    }

    val greetingLine = remember(nowMs, settings.greetingEnabled) {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val dayShort = SimpleDateFormat("EEE dd.MM", Locale.US).format(Date(nowMs)).uppercase()
        if (!settings.greetingEnabled) {
            "DASHBOARD // $dayShort"
        } else {
            val hr = cal.get(Calendar.HOUR_OF_DAY)
            val greet = when {
                hr in 5..11 -> "GOOD MORNING"
                hr in 12..16 -> "GOOD AFTERNOON"
                hr in 17..22 -> "GOOD EVENING"
                else -> "LATE NIGHT"
            }
            "$greet // $dayShort"
        }
    }

    val watchingList = remember(libraryEntries) {
        libraryEntries.filter { it.status == LibraryStatus.WATCHING }
    }
    val completedCount = remember(libraryEntries) {
        libraryEntries.count { it.status == LibraryStatus.COMPLETED }
    }
    val planCount = remember(libraryEntries) {
        libraryEntries.count { it.status == LibraryStatus.PLAN_TO_WATCH }
    }
    val totalEpisodesWatched = remember(libraryEntries) {
        libraryEntries.sumOf { it.episodesWatched }
    }
    val daysWatchedStr = remember(libraryEntries) {
        val mins = libraryEntries.sumOf { it.episodesWatched * (it.durationMin ?: 24) }
        String.format(Locale.US, "%.1f", mins / 1440.0)
    }
    val scoredEntries = remember(libraryEntries) {
        libraryEntries.filter { it.userScore > 0 }
    }
    val meanScoreStr = remember(scoredEntries) {
        if (scoredEntries.isEmpty()) "—"
        else String.format(Locale.US, "%.1f", scoredEntries.map { it.userScore }.average())
    }
    val rankInfo = remember(libraryEntries) {
        RankSystem.calculate(libraryEntries)
    }
    val airingMapByUid = remember(state.airingToday) {
        state.airingToday.associateBy { it.anime.uid }
    }
    val todayEpCount = remember(activityHeatmap, nowMs) {
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        activityHeatmap[todayIso] ?: 0
    }
    val streakDays = remember(activityHeatmap, nowMs) {
        calculateCurrentStreak(activityHeatmap, nowMs)
    }

    val orderedSections = remember(settings.homeSections) {
        settings.homeSections.filter { it.visible }
    }

    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = { homeViewModel.refresh() },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.isFallback || state.refreshing) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.isFallback) {
                            Text(
                                text = "SRC: ${state.actualSource.displayName} (FALLBACK)",
                                style = type.microLabel,
                                color = colors.warn
                            )
                        } else {
                            Spacer(Modifier.width(1.dp))
                        }
                        if (state.refreshing) {
                            Text(
                                text = "[ REFRESHING ▖ ]",
                                style = type.microLabel,
                                color = colors.accentText
                            )
                        }
                    }
                }
            }

            // DASHBOARD HERO CARD
            item {
                HomeDashboardHero(
                    greetingLine = greetingLine,
                    userName = settings.userName,
                    nameFont = settings.nameFontOption,
                    avatarPreset = settings.avatarPreset,
                    avatarSeed = settings.avatarSeed,
                    rank = rankInfo,
                    watchingCount = watchingList.size,
                    completedCount = completedCount,
                    planCount = planCount,
                    episodesWatched = totalEpisodesWatched,
                    daysWatched = daysWatchedStr,
                    meanScore = meanScoreStr,
                    ratedCount = scoredEntries.size,
                    totalCount = libraryEntries.size,
                    todayEpCount = todayEpCount,
                    airingTodayCount = state.airingTodayTotalCount,
                    streakDays = streakDays,
                    heatmap = activityHeatmap,
                    nowMs = nowMs,
                    canContinue = watchingList.isNotEmpty(),
                    onOpenWatching = { appViewModel.navigateToList(LibraryStatus.WATCHING) },
                    onOpenCompleted = { appViewModel.navigateToList(LibraryStatus.COMPLETED) },
                    onOpenPlan = { appViewModel.navigateToList(LibraryStatus.PLAN_TO_WATCH) },
                    onOpenStats = { appViewModel.navigateToStats() },
                    onOpenCalendar = { appViewModel.navigateToCalendar() },
                    onContinue = {
                        val first = watchingList.firstOrNull()
                        if (first != null) appViewModel.navigateToDetail(first.source, first.id)
                        else appViewModel.navigateToFindBrowse()
                    },
                    onRandom = { appViewModel.executeCommand("random") },
                    onSearch = { appViewModel.navigateToFindBrowse() }
                )
            }

            if (state.error != null) {
                item {
                    TuiErrorBanner(
                        message = state.error!!,
                        onRetry = { homeViewModel.refresh() },
                        onSwitchSource = { homeViewModel.tryAnotherSource() }
                    )
                }
            }

            if (state.autoRecoverNote != null) {
                item {
                    Text(
                        text = "> ${state.autoRecoverNote}",
                        style = type.microLabel,
                        color = colors.accentText
                    )
                }
            }

            if (!state.loading && state.trending.isEmpty() && state.seasonal.isEmpty() && state.error == null) {
                item {
                    TuiAsciiEmpty(
                        title = "NO FEED ITEMS RETURNED",
                        subtitle = "Source ${state.actualSource.displayName} returned 0 titles. Retry or switch source.",
                        actionLabel = "TRY ANOTHER SOURCE",
                        onAction = { homeViewModel.tryAnotherSource() }
                    )
                }
            }

            // CONFIGURED SECTIONS
            orderedSections.forEach { sectionConfig ->
                item(key = "home_section_${sectionConfig.id.name}") {
                    HomeSectionRenderer(
                        config = sectionConfig,
                        state = state,
                        watchingList = watchingList,
                        libraryEntries = libraryEntries,
                        libraryMap = libraryMap,
                        airingByUid = airingMapByUid,
                        nowMs = nowMs,
                        appViewModel = appViewModel,
                        homeViewModel = homeViewModel
                    )
                }
            }
        }
    }

    // First-run onboarding prompt
    if (!bootState.visible && !settings.profileOnboarded) {
        OnboardingNameSheet(
            initialName = settings.userName,
            preset = settings.avatarPreset,
            seed = settings.avatarSeed,
            onContinue = { name ->
                appViewModel.setUserName(name, markOnboarded = true)
            },
            onSkip = { appViewModel.markProfileOnboarded() }
        )
    }
}

@Composable
private fun HomeDashboardHero(
    greetingLine: String,
    userName: String,
    nameFont: com.example.data.model.NameFontOption,
    avatarPreset: Int,
    avatarSeed: Int,
    rank: com.example.ui.components.UserRankInfo,
    watchingCount: Int,
    completedCount: Int,
    planCount: Int,
    episodesWatched: Int,
    daysWatched: String,
    meanScore: String,
    ratedCount: Int,
    totalCount: Int,
    todayEpCount: Int,
    airingTodayCount: Int,
    streakDays: Int,
    heatmap: Map<String, Int>,
    nowMs: Long,
    canContinue: Boolean,
    onOpenWatching: () -> Unit,
    onOpenCompleted: () -> Unit,
    onOpenPlan: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenCalendar: () -> Unit,
    onContinue: () -> Unit,
    onRandom: () -> Unit,
    onSearch: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val reducedMotion = rememberReducedMotion()
    val cursorOn = if (reducedMotion) true else {
        val transition = rememberInfiniteTransition(label = "hero_cursor")
        val alpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = 900
                    1f at 0
                    1f at 440
                    0f at 450
                    0f at 899
                },
                repeatMode = RepeatMode.Restart
            ),
            label = "cursor_blink"
        )
        alpha > 0.5f
    }

    val cleanName = userName.trim().ifBlank { "OPERATOR" }.uppercase()
    val nameFontFamily = nameFont.toFontFamily()
    val heroTextSize = when {
        cleanName.length >= 13 -> 17.sp
        cleanName.length >= 9 -> 20.sp
        else -> 24.sp
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .tuiCornerBrackets(colors.ink)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = greetingLine,
            style = type.microLabel,
            color = colors.inkDim
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PixelIdenticonAvatar(
                name = cleanName,
                preset = avatarPreset,
                seed = avatarSeed,
                size = 50.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "HEY, $cleanName${if (cursorOn) "_" else " "}",
                    style = type.displayMedium.copy(
                        fontFamily = nameFontFamily,
                        fontSize = heroTextSize,
                        lineHeight = (heroTextSize.value + 4f).sp
                    ),
                    color = colors.ink,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LV ${rank.level.toString().padStart(2, '0')} // ${rank.tierTitle}",
                        style = type.microLabel,
                        color = colors.accentText
                    )
                    Text(
                        text = "${rank.xp} XP",
                        style = type.microLabel,
                        color = colors.inkDim
                    )
                }
                TuiSegBar(
                    value = rank.progressFraction,
                    max = 1f,
                    segments = 14,
                    segmentHeight = 5.dp
                )
            }
        }

        // 2x3 Tappable Overview Grid
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HeroStatCell("WATCHING", watchingCount.toString().padStart(2, '0'), onOpenWatching, Modifier.weight(1f))
                HeroStatCell("COMPLETED", completedCount.toString().padStart(2, '0'), onOpenCompleted, Modifier.weight(1f))
                HeroStatCell("PLAN", planCount.toString().padStart(2, '0'), onOpenPlan, Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HeroStatCell("EPISODES", episodesWatched.toString(), onOpenStats, Modifier.weight(1f))
                HeroStatCell("DAYS", daysWatched, onOpenStats, Modifier.weight(1f))
                HeroStatCell(
                    label = "MEAN",
                    value = meanScore,
                    onClick = onOpenStats,
                    modifier = Modifier.weight(1f),
                    subCaption = "RATED $ratedCount/$totalCount"
                )
            }
        }

        // Today + 7d sparkline + streak strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.bg, RoundedCornerShape(2.dp))
                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                .clickable(onClick = onOpenCalendar)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "TODAY: +${todayEpCount}EP // ${airingTodayCount} AIRING",
                style = type.microLabel,
                color = colors.ink
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniWeekSparkline(heatmap = heatmap, nowMs = nowMs)
                Text(
                    text = "STK:${streakDays}D",
                    style = type.microLabel,
                    color = if (streakDays > 0) colors.accentText else colors.inkDim
                )
            }
        }

        // Quick Actions Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TuiBtn(
                label = if (canContinue) "CONTINUE" else "START",
                onClick = onContinue,
                variant = TuiBtnVariant.ACCENT,
                bracketed = false,
                minHeight = 40.dp,
                leadingIcon = { tint -> PixelIcon(PixelIconType.PLAY, tint = tint, size = 12.dp) },
                modifier = Modifier.weight(1f).testTag("hero_continue_btn")
            )
            TuiBtn(
                label = "RANDOM",
                onClick = onRandom,
                variant = TuiBtnVariant.OUTLINE,
                bracketed = false,
                minHeight = 40.dp,
                leadingIcon = { tint -> PixelIcon(PixelIconType.DICE, tint = tint, size = 12.dp) },
                modifier = Modifier.weight(1f).testTag("hero_random_btn")
            )
            TuiBtn(
                label = "SEARCH",
                onClick = onSearch,
                variant = TuiBtnVariant.OUTLINE,
                bracketed = false,
                minHeight = 40.dp,
                leadingIcon = { tint -> PixelIcon(PixelIconType.SEARCH, tint = tint, size = 12.dp) },
                modifier = Modifier.weight(1f).testTag("hero_search_btn")
            )
        }
    }
}

@Composable
private fun HeroStatCell(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subCaption: String? = null
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    Column(
        modifier = modifier
            .background(colors.bg, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(text = label, style = type.microLabel, color = colors.inkDim, maxLines = 1)
        Text(text = value, style = type.h2, color = colors.ink, maxLines = 1)
        if (subCaption != null) {
            Text(text = subCaption, style = type.microLabel, color = colors.inkDim, maxLines = 1)
        }
    }
}

@Composable
private fun MiniWeekSparkline(heatmap: Map<String, Int>, nowMs: Long) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val spark = remember(heatmap, nowMs) {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        buildString {
            for (d in 6 downTo 0) {
                val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -d) }
                val cnt = heatmap[fmt.format(c.time)] ?: 0
                append(
                    when {
                        cnt == 0 -> '░'
                        cnt == 1 -> '▒'
                        cnt in 2..3 -> '▓'
                        else -> '█'
                    }
                )
            }
        }
    }
    Text(
        text = spark,
        style = type.microLabel,
        color = colors.accentText
    )
}

@Composable
private fun HomeSectionRenderer(
    config: HomeSectionConfig,
    state: com.example.ui.viewmodel.HomeUiState,
    watchingList: List<LibraryEntry>,
    libraryEntries: List<LibraryEntry>,
    libraryMap: Map<String, LibraryEntry>,
    airingByUid: Map<String, AiringScheduleItem>,
    nowMs: Long,
    appViewModel: AppViewModel,
    homeViewModel: HomeViewModel
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    val expanded = !config.collapsed

    when (config.id) {
        HomeSectionId.CONTINUE_WATCHING -> {
            TuiPanel(
                title = "CONTINUE WATCHING (${watchingList.size})",
                collapsible = true,
                expanded = expanded,
                onExpandedChange = { appViewModel.toggleHomeSectionCollapsed(config.id) },
                heroBrackets = true
            ) {
                if (watchingList.isEmpty()) {
                    TuiAsciiEmpty(
                        title = "NOTHING IN WATCHING",
                        subtitle = "Start tracking an anime to log episodes here.",
                        actionLabel = "BROWSE ANIME",
                        onAction = { appViewModel.navigateToFindBrowse() }
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(watchingList.distinctBy { it.uid }, key = { it.uid }) { entry ->
                            val airing = airingByUid[entry.uid]
                            val nextEpNum = entry.episodesWatched + 1
                            val unairedCountdown = if (airing != null && airing.episode == nextEpNum && airing.airingAtSeconds > nowMs / 1000L) {
                                val diff = airing.airingAtSeconds - nowMs / 1000L
                                val hrs = diff / 3600
                                val mins = (diff % 3600) / 60
                                "EP ${nextEpNum.toString().padStart(2, '0')} AIRS IN ${hrs}h ${mins}m"
                            } else null

                            ContinueWatchingCard(
                                entry = entry,
                                titleLang = settings.titleLanguage,
                                unairedCountdown = unairedCountdown,
                                onOpen = { appViewModel.navigateToDetail(entry.source, entry.id) },
                                onIncrement = { appViewModel.incrementEpisode(entry.uid, 1) }
                            )
                        }
                    }
                }
            }
        }

        HomeSectionId.AIRING_TODAY -> {
            TuiPanel(
                title = "AIRING TODAY (${state.airingTodayTotalCount})",
                collapsible = true,
                expanded = expanded,
                onExpandedChange = { appViewModel.toggleHomeSectionCollapsed(config.id) },
                trailingHeader = {
                    Text(
                        text = "[ VIEW ALL → CAL ]",
                        style = type.microLabel,
                        color = colors.accentText,
                        modifier = Modifier.clickable { appViewModel.navigateToCalendar() }
                    )
                }
            ) {
                if ((state.loading || state.airingLoading) && state.airingToday.isEmpty()) {
                    TuiSkeletonBlock(height = 68.dp)
                } else if (state.airingToday.isEmpty()) {
                    Text(
                        text = "NO UPCOMING EPISODES SCHEDULED TODAY.",
                        style = type.microLabel,
                        color = colors.inkDim
                    )
                } else {
                    val nowSec = nowMs / 1000L
                    val ordered = remember(state.airingToday, libraryMap) {
                        state.airingToday.sortedWith(
                            compareByDescending<AiringScheduleItem> { libraryMap.containsKey(it.anime.uid) }
                                .thenBy { it.airingAtSeconds }
                        ).take(5)
                    }
                    val aired = ordered.filter { it.airingAtSeconds <= nowSec }
                    val upcoming = ordered.filter { it.airingAtSeconds > nowSec }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        aired.forEach { item ->
                            AiringTodayRow(
                                item = item,
                                inLib = libraryMap.containsKey(item.anime.uid),
                                isAired = true,
                                nowMs = nowMs,
                                onOpen = { appViewModel.navigateToDetail(item.anime.source, item.anime.id) },
                                onQuickAdd = { appViewModel.openQuickAdd(item.anime) }
                            )
                        }
                        if (aired.isNotEmpty() && upcoming.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(text = "NOW", style = type.microLabel, color = colors.accentText)
                                Box(Modifier.weight(1f)) { TuiDottedDivider(color = colors.accent) }
                            }
                        }
                        upcoming.forEach { item ->
                            AiringTodayRow(
                                item = item,
                                inLib = libraryMap.containsKey(item.anime.uid),
                                isAired = false,
                                nowMs = nowMs,
                                onOpen = { appViewModel.navigateToDetail(item.anime.source, item.anime.id) },
                                onQuickAdd = { appViewModel.openQuickAdd(item.anime) }
                            )
                        }
                    }
                }
            }
        }

        HomeSectionId.TRENDING -> {
            TuiPanel(
                title = "TRENDING NOW",
                collapsible = true,
                expanded = expanded,
                onExpandedChange = { appViewModel.toggleHomeSectionCollapsed(config.id) }
            ) {
                if (state.loading && state.trending.isEmpty()) {
                    TuiSkeletonBlock(height = 170.dp)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.trending.distinctBy { it.uid }, key = { it.uid }) { anime ->
                            Box(modifier = Modifier.width(138.dp)) {
                                TuiAnimeGridCard(
                                    anime = anime,
                                    libraryEntry = libraryMap[anime.uid],
                                    onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                    onLongPress = { appViewModel.openQuickAdd(anime) }
                                )
                            }
                        }
                    }
                }
            }
        }

        HomeSectionId.THIS_SEASON -> {
            TuiPanel(
                title = "THIS SEASON // ${state.seasonLabel}",
                collapsible = true,
                expanded = expanded,
                onExpandedChange = { appViewModel.toggleHomeSectionCollapsed(config.id) },
                trailingHeader = {
                    Text(
                        text = "[ VIEW ALL ]",
                        style = type.microLabel,
                        color = colors.accentText,
                        modifier = Modifier.clickable { appViewModel.navigateToFindSeasonal() }
                    )
                }
            ) {
                if ((state.loading || state.seasonalLoading) && state.seasonal.isEmpty()) {
                    TuiSkeletonBlock(height = 180.dp)
                } else if (state.seasonal.isEmpty()) {
                    HomeSectionEmptyOrRetry(
                        message = state.seasonalError ?: "NO SEASONAL TITLES RETURNED.",
                        isError = state.seasonalError != null,
                        onRetry = { homeViewModel.retryHomeSection(HomeSectionId.THIS_SEASON) }
                    )
                } else {
                    val rows = state.seasonal.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { anime ->
                                    Box(modifier = Modifier.weight(1f)) {
                                        TuiAnimeGridCard(
                                            anime = anime,
                                            libraryEntry = libraryMap[anime.uid],
                                            onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                            onLongPress = { appViewModel.openQuickAdd(anime) }
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        HomeSectionId.TOP_RATED -> {
            TuiPanel(
                title = "TOP RATED",
                collapsible = true,
                expanded = expanded,
                onExpandedChange = { appViewModel.toggleHomeSectionCollapsed(config.id) }
            ) {
                if ((state.loading || state.topRatedLoading) && state.topRated.isEmpty()) {
                    TuiSkeletonBlock(height = 140.dp)
                } else if (state.topRated.isEmpty()) {
                    HomeSectionEmptyOrRetry(
                        message = state.topRatedError ?: "NO TOP RATED TITLES RETURNED.",
                        isError = state.topRatedError != null,
                        onRetry = { homeViewModel.retryHomeSection(HomeSectionId.TOP_RATED) }
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.topRated.forEachIndexed { idx, anime ->
                            TuiAnimeListRow(
                                anime = anime,
                                libraryEntry = libraryMap[anime.uid],
                                rankIndex = idx + 1,
                                onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                onLongPress = { appViewModel.openQuickAdd(anime) }
                            )
                        }
                    }
                }
            }
        }

        HomeSectionId.MOST_POPULAR -> {
            TuiPanel(
                title = "MOST POPULAR",
                collapsible = true,
                expanded = expanded,
                onExpandedChange = { appViewModel.toggleHomeSectionCollapsed(config.id) }
            ) {
                if ((state.loading || state.mostPopularLoading) && state.mostPopular.isEmpty()) {
                    TuiSkeletonBlock(height = 140.dp)
                } else if (state.mostPopular.isEmpty()) {
                    HomeSectionEmptyOrRetry(
                        message = state.mostPopularError ?: "NO POPULAR TITLES RETURNED.",
                        isError = state.mostPopularError != null,
                        onRetry = { homeViewModel.retryHomeSection(HomeSectionId.MOST_POPULAR) }
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.mostPopular.forEachIndexed { idx, anime ->
                            TuiAnimeListRow(
                                anime = anime,
                                libraryEntry = libraryMap[anime.uid],
                                rankIndex = idx + 1,
                                onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                onLongPress = { appViewModel.openQuickAdd(anime) }
                            )
                        }
                    }
                }
            }
        }

        else -> {
            LaunchedEffect(config.id, expanded, state.activeSource, state.loading, libraryEntries.size) {
                if (expanded && !state.loading) {
                    homeViewModel.ensureCategoryLoaded(config.id, libraryEntries)
                }
            }
            val catData = state.categories[config.id]
            val panelTitle = when (config.id) {
                HomeSectionId.RECOMMENDATIONS ->
                    if (!catData?.anchorTitle.isNullOrBlank()) "BECAUSE YOU WATCHED ${catData?.anchorTitle}"
                    else config.id.defaultTitle
                HomeSectionId.GENRE_SPOTLIGHT -> "SPOTLIGHT // ${state.spotlightGenre.uppercase()}"
                else -> config.id.defaultTitle
            }
            TuiPanel(
                title = panelTitle,
                collapsible = true,
                expanded = expanded,
                onExpandedChange = { appViewModel.toggleHomeSectionCollapsed(config.id) },
                trailingHeader = if (config.id == HomeSectionId.FROM_PLAN) {
                    {
                        Text(
                            text = "[ REROLL ]",
                            style = type.microLabel,
                            color = colors.accentText,
                            modifier = Modifier.clickable { homeViewModel.rerollPlanPicks(libraryEntries) }
                        )
                    }
                } else null
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (config.id == HomeSectionId.GENRE_SPOTLIGHT) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SPOTLIGHT_GENRES.forEach { g ->
                                TuiChip(
                                    label = g,
                                    selected = state.spotlightGenre == g,
                                    minHeight = 30.dp,
                                    onClick = { homeViewModel.selectSpotlightGenre(g) }
                                )
                            }
                        }
                    }

                    val items = catData?.items.orEmpty()
                    when {
                        catData == null || catData.loading -> TuiSkeletonBlock(height = 150.dp)
                        items.isEmpty() && config.id == HomeSectionId.FROM_PLAN -> Text(
                            text = "ADD TITLES TO PLAN TO WATCH FOR PICKS.",
                            style = type.microLabel,
                            color = colors.inkDim
                        )
                        items.isEmpty() -> HomeSectionEmptyOrRetry(
                            message = catData.error ?: "NO ITEMS AVAILABLE RIGHT NOW.",
                            isError = catData.error != null,
                            onRetry = { homeViewModel.ensureCategoryLoaded(config.id, libraryEntries, force = true) }
                        )
                        else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(items.distinctBy { it.uid }, key = { "${config.id.name}_${it.uid}" }) { anime ->
                                Box(modifier = Modifier.width(136.dp)) {
                                    TuiAnimeGridCard(
                                        anime = anime,
                                        libraryEntry = libraryMap[anime.uid],
                                        onClick = { appViewModel.navigateToDetail(anime.source, anime.id) },
                                        onLongPress = { appViewModel.openQuickAdd(anime) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSectionEmptyOrRetry(
    message: String,
    isError: Boolean,
    onRetry: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = message,
            style = type.microLabel,
            color = if (isError) colors.err else colors.inkDim,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Text(
            text = "[ RETRY ]",
            style = type.microLabel,
            color = colors.accentText,
            modifier = Modifier
                .clickable(onClick = onRetry)
                .padding(horizontal = 4.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun AiringTodayRow(
    item: AiringScheduleItem,
    inLib: Boolean,
    isAired: Boolean,
    nowMs: Long,
    onOpen: () -> Unit,
    onQuickAdd: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault())
        .format(Date(item.airingAtSeconds * 1000L))
    val diffSec = item.airingAtSeconds - (nowMs / 1000L)
    val countdown = if (diffSec > 0) {
        val hrs = diffSec / 3600
        val mins = (diffSec % 3600) / 60
        "IN ${hrs.toString().padStart(2, '0')}h ${mins.toString().padStart(2, '0')}m"
    } else {
        "AIRED"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.bg, RoundedCornerShape(2.dp))
            .border(1.dp, if (inLib) colors.accent else colors.line, RoundedCornerShape(2.dp))
            .clickable(onClick = onOpen)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (inLib) {
                Text(text = "●", style = type.microLabel, color = colors.accentText)
            }
            Text(
                text = timeStr,
                style = type.h2,
                color = if (isAired) colors.inkDim else colors.accentText
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.anime.title.preferred(settings.titleLanguage),
                style = type.bodyCompact,
                color = if (isAired) colors.inkDim else colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "EP ${item.episode.toString().padStart(2, '0')} // $countdown",
                style = type.microLabel,
                color = colors.inkDim
            )
        }
        TuiBtn(
            label = if (inLib) "✓ IN LIST" else "+ LIST",
            onClick = onQuickAdd,
            minHeight = 36.dp,
            variant = if (inLib) TuiBtnVariant.SOLID else TuiBtnVariant.OUTLINE
        )
    }
}

@Composable
private fun ContinueWatchingCard(
    entry: LibraryEntry,
    titleLang: com.example.data.model.TitleLanguage,
    unairedCountdown: String?,
    onOpen: () -> Unit,
    onIncrement: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val title = entry.displayTitle(titleLang)
    val totalStr = TuiFormatters.formatEpisodes(entry.totalEpisodes)
    val curStr = entry.episodesWatched.toString().padStart(2, '0')
    val nextEpStr = (entry.episodesWatched + 1).toString().padStart(2, '0')
    val canIncrement = (entry.totalEpisodes == null || entry.episodesWatched < entry.totalEpisodes) && unairedCountdown == null

    Row(
        modifier = Modifier
            .width(286.dp)
            .background(colors.bg, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .clickable(onClick = onOpen)
            .padding(9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TuiPosterImage(
            url = entry.posterSmall.ifBlank { entry.posterMedium.ifBlank { entry.posterLarge } },
            targetWidthDp = 58,
            isPinnedOffline = true,
            isAdult = entry.genres.any { it.equals("Hentai", true) || it.equals("Erotica", true) },
            title = title,
            coverColorHex = entry.posterColor,
            modifier = Modifier.size(width = 58.dp, height = 82.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = title,
                style = type.bodyCompact,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "EP $curStr/$totalStr · NEXT: $nextEpStr",
                style = type.microLabel,
                color = colors.accentText
            )
            TuiSegBar(
                value = entry.episodesWatched.toFloat(),
                max = (entry.totalEpisodes ?: (entry.episodesWatched + 1).coerceAtLeast(12)).toFloat(),
                segments = 14,
                segmentHeight = 7.dp
            )
            TuiBtn(
                label = unairedCountdown ?: "+1 EP",
                onClick = onIncrement,
                enabled = canIncrement,
                minHeight = 36.dp,
                variant = TuiBtnVariant.SOLID,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun OnboardingNameSheet(
    initialName: String,
    preset: Int,
    seed: Int,
    onContinue: (String) -> Unit,
    onSkip: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    var name by remember { mutableStateOf(initialName.take(16)) }

    TuiBottomSheet(title = "INITIALIZE OPERATOR", onDismiss = onSkip) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PixelIdenticonAvatar(
                    name = name.ifBlank { "OPERATOR" },
                    preset = preset,
                    seed = seed,
                    size = 48.dp
                )
                Column {
                    Text(
                        text = "> WHAT SHOULD I CALL YOU?_",
                        style = type.h2,
                        color = colors.ink
                    )
                    Text(
                        text = "Shown on your Home terminal. Change anytime in SYS.",
                        style = type.microLabel,
                        color = colors.inkDim
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bg, RoundedCornerShape(2.dp))
                    .border(1.dp, colors.ink, RoundedCornerShape(2.dp))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(text = ">", style = type.body, color = colors.accentText)
                BasicTextField(
                    value = name,
                    onValueChange = { if (it.length <= 16) name = it },
                    singleLine = true,
                    textStyle = type.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.accent),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (name.isEmpty()) Text("OPERATOR", style = type.bodyCompact, color = colors.inkDim)
                            inner()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                Text(text = "${name.length}/16", style = type.microLabel, color = colors.inkDim)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TuiBtn(
                    label = "SKIP",
                    onClick = onSkip,
                    variant = TuiBtnVariant.OUTLINE,
                    modifier = Modifier.weight(1f)
                )
                TuiBtn(
                    label = "CONTINUE",
                    onClick = { onContinue(name.ifBlank { "OPERATOR" }) },
                    variant = TuiBtnVariant.ACCENT,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun calculateCurrentStreak(heatmap: Map<String, Int>, nowMs: Long): Int {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
    var streak = 0
    val todayIso = fmt.format(cal.time)
    if ((heatmap[todayIso] ?: 0) == 0) {
        cal.add(Calendar.DAY_OF_YEAR, -1)
    }
    while (streak < 365) {
        val iso = fmt.format(cal.time)
        if ((heatmap[iso] ?: 0) > 0) {
            streak++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        } else {
            break
        }
    }
    return streak
}
