package com.example

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ListAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.model.AnimeSource
import com.example.data.model.LibraryStatus
import com.example.data.model.SourceStatus
import com.example.ui.components.AniLsLogoMark
import com.example.ui.components.CommandHelpSheet
import com.example.ui.components.QuickAddStatusSheet
import com.example.ui.components.SourceSwitcherSheet
import com.example.ui.components.SplashBootOverlay
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiCanvasScaffoldBackground
import com.example.ui.components.TuiCommandBar
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiToastBanner
import com.example.ui.screens.CalendarScreen
import com.example.ui.screens.DetailScreen
import com.example.ui.screens.FindScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ListScreen
import com.example.ui.screens.SystemScreen
import com.example.ui.theme.AniLsTheme
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.AppNavigationEvent
import com.example.ui.viewmodel.AppViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class NavSlot(
    val route: String,
    val code: String,
    val title: String,
    val icon: ImageVector
)

private val BOTTOM_SLOTS = listOf(
    NavSlot("home", "HOM", "HOME", Icons.Outlined.Home),
    NavSlot("find", "FND", "FIND", Icons.Outlined.Search),
    NavSlot("list", "LST", "MY LIST", Icons.Outlined.ListAlt),
    NavSlot("cal", "CAL", "CALENDAR", Icons.Outlined.CalendarMonth),
    NavSlot("sys", "SYS", "SYSTEM", Icons.Outlined.Settings)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val appViewModel: AppViewModel = viewModel()
            val settings by appViewModel.settings.collectAsStateWithLifecycle()
            val networkStatus by appViewModel.networkStatus.collectAsStateWithLifecycle()

            AniLsTheme(settings = settings, networkStatus = networkStatus) {
                AniLsRootShell(appViewModel = appViewModel)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AniLsRootShell(appViewModel: AppViewModel) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "home"
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    val bootState by appViewModel.bootState.collectAsStateWithLifecycle()
    val toastState by appViewModel.toastState.collectAsStateWithLifecycle()
    val quickAddAnime by appViewModel.quickAddAnime.collectAsStateWithLifecycle()
    val libraryMap by appViewModel.libraryMap.collectAsStateWithLifecycle()
    val sourceSheetOpen by appViewModel.sourceSheetOpen.collectAsStateWithLifecycle()
    val cmdBarOpen by appViewModel.cmdBarOpen.collectAsStateWithLifecycle()
    val terminalOutput by appViewModel.terminalOutput.collectAsStateWithLifecycle()
    val commandHistory by appViewModel.commandHistory.collectAsStateWithLifecycle()
    val helpOutput by appViewModel.helpOutput.collectAsStateWithLifecycle()
    val serverHealth by appViewModel.serverHealth.collectAsStateWithLifecycle()

    var pendingSearchQuery by remember { mutableStateOf<String?>(null) }
    var pendingGenreFilter by remember { mutableStateOf<String?>(null) }
    var pendingStudioFilter by remember { mutableStateOf<String?>(null) }
    var pendingSeasonPreset by remember { mutableStateOf(false) }
    var pendingListStatus by remember { mutableStateOf<LibraryStatus?>(null) }
    var sysInitialTab by remember { mutableIntStateOf(0) }
    var pendingImportJson by remember { mutableStateOf<String?>(null) }

    val exportJsonLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val json = appViewModel.libraryRepo.exportJson()
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                appViewModel.showToast("EXPORTED LIBRARY JSON")
            }
        }
    }

    val exportXmlLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/xml")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val xml = appViewModel.libraryRepo.exportMalXml()
                context.contentResolver.openOutputStream(uri)?.use { it.write(xml.toByteArray()) }
                appViewModel.showToast("EXPORTED MAL XML")
            }
        }
    }

    val importJsonLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val content = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!content.isNullOrBlank()) {
                pendingImportJson = content
            } else {
                appViewModel.showToast("ERR // COULD NOT READ FILE")
            }
        }
    }

    LaunchedEffect(Unit) {
        appViewModel.navEvents.collect { event ->
            when (event) {
                is AppNavigationEvent.OpenDetail -> {
                    navController.navigate("detail/${event.source.name}/${event.id}")
                }
                is AppNavigationEvent.OpenTab -> {
                    event.searchQuery?.let { pendingSearchQuery = it }
                    event.genreFilter?.let { pendingGenreFilter = it }
                    event.studioFilter?.let { pendingStudioFilter = it }
                    if (event.seasonPreset) pendingSeasonPreset = true
                    event.listStatus?.let { pendingListStatus = it }
                    navController.navigate(event.tabRoute) {
                        popUpTo("home") { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
                AppNavigationEvent.TriggerExport -> exportJsonLauncher.launch("anils_library_backup.json")
                AppNavigationEvent.TriggerImport -> importJsonLauncher.launch(arrayOf("application/json", "*/*"))
            }
        }
    }

    // Live clock in top bar (paused when app is backgrounded)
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
    val clockStr = remember(nowMs) {
        SimpleDateFormat("EEE dd.MM.yy HH:mm", Locale.US).format(Date(nowMs)).uppercase()
    }

    val isDetailRoute = currentRoute.startsWith("detail/")
    val activeSlotIndex = BOTTOM_SLOTS.indexOfFirst { it.route == currentRoute }
    val screenLabel = when {
        isDetailRoute -> "DETAIL"
        activeSlotIndex >= 0 -> BOTTOM_SLOTS[activeSlotIndex].title
        else -> "ANI_LS"
    }
    val imeVisible = WindowInsets.isImeVisible

    TuiCanvasScaffoldBackground {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // TOP BAR
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.bg.copy(alpha = 0.94f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AniLsLogoMark(size = 26.dp, blinkCursor = true)
                            Text(
                                text = "ANI_LS // $screenLabel",
                                style = type.h2,
                                color = colors.ink
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(colors.surface, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .clickable { appViewModel.setSourceSheetOpen(true) }
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                                    .testTag("top_source_chip")
                            ) {
                                Text(
                                    text = "${settings.primarySource.shortCode} ▾",
                                    style = type.microLabel,
                                    color = colors.ink
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .background(
                                        if (cmdBarOpen) colors.selBg else colors.surface,
                                        RoundedCornerShape(2.dp)
                                    )
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .clickable { appViewModel.toggleCmdBar() }
                                    .padding(horizontal = 7.dp, vertical = 5.dp)
                                    .testTag("top_cmd_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Terminal,
                                    contentDescription = "Command Bar",
                                    tint = if (cmdBarOpen) colors.selFg else colors.ink,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    if (!isDetailRoute) {
                        TuiDottedDivider()

                        val netStatus = TuiTheme.network
                        val saverActive = TuiTheme.isDataSaverActive
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = clockStr,
                                style = type.microLabel,
                                color = colors.inkDim
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!netStatus.isOnline) {
                                    Text(
                                        text = "[OFFLINE]",
                                        style = type.microLabel,
                                        color = colors.err
                                    )
                                } else if (saverActive) {
                                    Text(
                                        text = "[SAVER]",
                                        style = type.microLabel,
                                        color = colors.warn
                                    )
                                }
                                // Clickable source health indicator (enabled providers)
                                val visibleSources = remember(settings.enabledProviders, settings.providerOrder) {
                                    settings.providerOrder.filter { settings.isProviderEnabled(it) }.ifEmpty { AnimeSource.entries }
                                }
                                Row(
                                    modifier = Modifier
                                        .clickable { appViewModel.setSourceSheetOpen(true) }
                                        .padding(vertical = 1.dp)
                                        .testTag("source_health_strip"),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    visibleSources.forEach { src ->
                                        val h = serverHealth[src]?.status ?: SourceStatus.CHECKING
                                        val dot = when (h) {
                                            SourceStatus.OK -> "●"
                                            SourceStatus.SLOW, SourceStatus.DEGRADED -> "◐"
                                            SourceStatus.DOWN -> "○"
                                            SourceStatus.CHECKING -> "◌"
                                        }
                                        val dotColor = when (h) {
                                            SourceStatus.OK -> colors.ok
                                            SourceStatus.SLOW, SourceStatus.DEGRADED -> colors.warn
                                            SourceStatus.DOWN -> colors.err
                                            SourceStatus.CHECKING -> colors.inkDim
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = src.shortCode,
                                                style = type.microLabel,
                                                color = if (src == settings.primarySource) colors.ink else colors.inkDim,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            Text(
                                                text = dot,
                                                style = type.microLabel,
                                                color = dotColor,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TOP TOAST BANNER
                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                    TuiToastBanner(
                        message = toastState?.message,
                        undoLabel = toastState?.undoLabel,
                        onUndo = toastState?.onUndo,
                        onDismiss = { appViewModel.dismissToast() }
                    )
                }

                // MAIN SCREEN CONTENT (with horizontal tab swipe on top-level tabs)
                var tabSwipeDrag by remember { mutableFloatStateOf(0f) }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .then(
                            if (!isDetailRoute && activeSlotIndex >= 0) {
                                Modifier.pointerInput(currentRoute) {
                                    detectHorizontalDragGestures(
                                        onDragEnd = {
                                            if (tabSwipeDrag < -140f && activeSlotIndex < BOTTOM_SLOTS.lastIndex) {
                                                val next = BOTTOM_SLOTS[activeSlotIndex + 1].route
                                                navController.navigate(next) {
                                                    popUpTo("home") { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            } else if (tabSwipeDrag > 140f && activeSlotIndex > 0) {
                                                val prev = BOTTOM_SLOTS[activeSlotIndex - 1].route
                                                navController.navigate(prev) {
                                                    popUpTo("home") { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            }
                                            tabSwipeDrag = 0f
                                        },
                                        onDragCancel = { tabSwipeDrag = 0f },
                                        onHorizontalDrag = { _, dragAmount ->
                                            tabSwipeDrag += dragAmount
                                        }
                                    )
                                }
                            } else Modifier
                        )
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = "home",
                        enterTransition = {
                            slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(140)) + fadeIn(tween(120))
                        },
                        exitTransition = {
                            slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(140)) + fadeOut(tween(120))
                        },
                        popEnterTransition = {
                            slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(140)) + fadeIn(tween(120))
                        },
                        popExitTransition = {
                            slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(140)) + fadeOut(tween(120))
                        }
                    ) {
                        composable("home") {
                            HomeScreen(appViewModel = appViewModel)
                        }
                        composable("find") {
                            FindScreen(
                                appViewModel = appViewModel,
                                initialQuery = pendingSearchQuery,
                                initialGenre = pendingGenreFilter,
                                initialStudio = pendingStudioFilter,
                                initialSeasonPreset = pendingSeasonPreset,
                                onConsumedPreset = {
                                    pendingSearchQuery = null
                                    pendingGenreFilter = null
                                    pendingStudioFilter = null
                                    pendingSeasonPreset = false
                                }
                            )
                        }
                        composable("list") {
                            ListScreen(
                                appViewModel = appViewModel,
                                initialStatusFilter = pendingListStatus,
                                onConsumedPreset = { pendingListStatus = null },
                                onTriggerExportJson = { exportJsonLauncher.launch("anils_library.json") },
                                onTriggerExportXml = { exportXmlLauncher.launch("anils_mal_export.xml") },
                                onTriggerImportJson = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) }
                            )
                        }
                        composable("cal") {
                            CalendarScreen(appViewModel = appViewModel)
                        }
                        composable("sys") {
                            SystemScreen(
                                appViewModel = appViewModel,
                                initialTab = sysInitialTab,
                                onTriggerExportJson = { exportJsonLauncher.launch("anils_library.json") },
                                onTriggerExportXml = { exportXmlLauncher.launch("anils_mal_export.xml") },
                                onTriggerImportJson = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) }
                            )
                        }
                        composable(
                            route = "detail/{source}/{id}",
                            arguments = listOf(
                                navArgument("source") { this.type = NavType.StringType },
                                navArgument("id") { this.type = NavType.StringType }
                            )
                        ) { entry ->
                            val srcName = entry.arguments?.getString("source") ?: AnimeSource.ANILIST.name
                            val id = entry.arguments?.getString("id") ?: "1"
                            val src = AnimeSource.entries.firstOrNull { it.name == srcName } ?: AnimeSource.ANILIST
                            DetailScreen(
                                source = src,
                                animeId = id,
                                appViewModel = appViewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }

                    // Dim scrim behind command bar
                    if (cmdBarOpen) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.42f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { appViewModel.toggleCmdBar(false) }
                                )
                        )
                    }
                }

                // COLLAPSIBLE COMMAND BAR
                TuiCommandBar(
                    visible = cmdBarOpen,
                    terminalOutput = terminalOutput,
                    commandHistory = commandHistory,
                    onExecute = { appViewModel.executeCommand(it) },
                    onClearOutput = { appViewModel.clearTerminalOutput() },
                    onClose = { appViewModel.toggleCmdBar(false) }
                )

                // 5-SLOT BOTTOM NAV BAR (hidden when keyboard is open)
                if (!imeVisible) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.surface)
                            .border(1.dp, colors.line)
                            .navigationBarsPadding()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BOTTOM_SLOTS.forEach { slot ->
                            val active = currentRoute == slot.route
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(
                                        if (active) colors.selBg else colors.surface,
                                        RoundedCornerShape(2.dp)
                                    )
                                    .border(
                                        1.dp,
                                        if (active) colors.selBg else colors.line.copy(alpha = 0.45f),
                                        RoundedCornerShape(2.dp)
                                    )
                                    .clickable {
                                        if (slot.route == "sys") sysInitialTab = 0
                                        navController.navigate(slot.route) {
                                            popUpTo("home") { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                    .padding(vertical = 7.dp)
                                    .testTag("nav_${slot.code.lowercase()}"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = slot.icon,
                                    contentDescription = slot.title,
                                    tint = if (active) colors.selFg else colors.ink,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = slot.code,
                                    style = type.microLabel,
                                    color = if (active) colors.selFg else colors.inkDim
                                )
                            }
                        }
                    }
                }
            }
        }

        // SHEETS
        quickAddAnime?.let { target ->
            QuickAddStatusSheet(
                anime = target,
                existingEntry = libraryMap[target.uid],
                onSelectStatus = { st -> appViewModel.addOrUpdateStatus(target, st) },
                onSetScore = { score -> appViewModel.updateScore(target.uid, score) },
                onRemove = { appViewModel.removeFromLibrary(target.uid) },
                onOpenDetail = { appViewModel.navigateToDetail(target.source, target.id) },
                onDismiss = { appViewModel.closeQuickAdd() }
            )
        }

        if (sourceSheetOpen) {
            SourceSwitcherSheet(
                currentSource = settings.primarySource,
                serverHealth = serverHealth,
                onReping = { appViewModel.repingSources() },
                onSelectSource = { appViewModel.setPrimarySource(it) },
                onDismiss = { appViewModel.setSourceSheetOpen(false) }
            )
        }

        helpOutput?.let { lines ->
            CommandHelpSheet(
                lines = lines,
                onDismiss = { appViewModel.closeHelpOutput() }
            )
        }

        pendingImportJson?.let { rawJson ->
            TuiBottomSheet(title = "IMPORT LIBRARY JSON", onDismiss = { pendingImportJson = null }) {
                Text(
                    text = "Choose how to import this backup into your on-device library:",
                    style = type.body,
                    color = colors.ink
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TuiBtn(
                        label = "MERGE",
                        onClick = {
                            scope.launch {
                                val count = runCatching { appViewModel.libraryRepo.importJson(rawJson, replaceAll = false) }.getOrDefault(-1)
                                appViewModel.showToast(if (count >= 0) "IMPORTED $count ENTRIES (MERGED)" else "ERR // INVALID JSON")
                                pendingImportJson = null
                            }
                        },
                        variant = TuiBtnVariant.OUTLINE,
                        modifier = Modifier.weight(1f)
                    )
                    TuiBtn(
                        label = "REPLACE ALL",
                        onClick = {
                            scope.launch {
                                val count = runCatching { appViewModel.libraryRepo.importJson(rawJson, replaceAll = true) }.getOrDefault(-1)
                                appViewModel.showToast(if (count >= 0) "IMPORTED $count ENTRIES (REPLACED)" else "ERR // INVALID JSON")
                                pendingImportJson = null
                            }
                        },
                        variant = TuiBtnVariant.ACCENT,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // SPLASH BOOT SEQUENCE
        SplashBootOverlay(
            bootState = bootState,
            onSkip = { appViewModel.skipBoot() }
        )
    }
}
