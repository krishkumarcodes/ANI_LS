package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.api.ProviderRegistry
import com.example.data.model.AnimeSource
import com.example.data.model.AppFontOption
import com.example.data.model.AppThemeMode
import com.example.data.model.DataSaverMode
import com.example.data.model.FontSizeScale
import com.example.data.model.HdPostersMode
import com.example.data.model.NameFontOption
import com.example.data.model.PosterFxMode
import com.example.data.model.SourceStatus
import com.example.data.model.TitleLanguage
import com.example.data.model.ViewMode
import com.example.ui.components.PixelIdenticonAvatar
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiKVTable
import com.example.ui.components.TuiPanel
import com.example.ui.components.TuiSegmented
import com.example.ui.components.TuiToggleRow
import com.example.ui.theme.AmberTuiColors
import com.example.ui.theme.BlueprintTuiColors
import com.example.ui.theme.ConcreteTuiColors
import com.example.ui.theme.InkTuiColors
import com.example.ui.theme.PaperTuiColors
import com.example.ui.theme.PhosphorTuiColors
import com.example.ui.theme.SakuraTuiColors
import com.example.ui.theme.SlateTuiColors
import com.example.ui.theme.TuiTheme
import com.example.ui.theme.toFontFamily
import com.example.ui.viewmodel.AppViewModel
import kotlinx.coroutines.launch
import java.util.Locale

internal val SETTINGS_SECTIONS = listOf(
    "PROFILE" to 0,
    "THEME" to 1,
    "FONT" to 2,
    "SOURCES" to 3,
    "LAYOUT" to 4,
    "FX" to 5,
    "NET" to 6,
    "DATA" to 7
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsTabContent(
    appViewModel: AppViewModel,
    onTriggerExportJson: () -> Unit,
    onTriggerExportXml: () -> Unit,
    onTriggerImportJson: () -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val settings = TuiTheme.settings
    val dataSaverActive = TuiTheme.isDataSaverActive
    val imageCacheBytes by appViewModel.imageCacheBytes.collectAsStateWithLifecycle()
    val sessionBytesUsed by appViewModel.sessionBytesUsed.collectAsStateWithLifecycle()
    val serverHealth by appViewModel.serverHealth.collectAsStateWithLifecycle()
    val singleProviderTesting by appViewModel.singleProviderTesting.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val activeSectionIdx by remember {
        derivedStateOf { listState.firstVisibleItemIndex }
    }

    var adultConfirmOpen by remember { mutableStateOf(false) }
    var resetConfirmStep by remember { mutableIntStateOf(0) }
    var resetTypedText by remember { mutableStateOf("") }
    var nameInput by remember(settings.userName) { mutableStateOf(settings.userName) }

    val baseUrlDrafts = remember(settings.customBaseUrls) {
        mutableStateMapOf<AnimeSource, String>().apply {
            AnimeSource.entries.forEach { src ->
                put(src, settings.customBaseUrls[src].orEmpty())
            }
        }
    }

    LaunchedEffect(Unit) {
        appViewModel.refreshImageCacheStats()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Sticky mini-index chips with scroll-spy highlight
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface2.copy(alpha = 0.85f))
                .border(1.dp, colors.line)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SETTINGS_SECTIONS.forEach { (lbl, idx) ->
                TuiChip(
                    label = lbl,
                    selected = activeSectionIdx == idx,
                    minHeight = 32.dp,
                    modifier = Modifier.testTag("settings_nav_${lbl.lowercase()}"),
                    onClick = { scope.launch { listState.animateScrollToItem(idx) } }
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 14.dp, bottom = 18.dp, start = 12.dp, end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 0. PROFILE & NAME FONT
            item(key = "sec_profile") {
                TuiPanel(title = "OPERATOR PROFILE") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            PixelIdenticonAvatar(
                                name = nameInput.ifBlank { "OPERATOR" },
                                preset = settings.avatarPreset,
                                seed = settings.avatarSeed,
                                size = 48.dp
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(text = "DISPLAY NAME (MAX 16)", style = type.microLabel, color = colors.inkDim)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    BasicTextField(
                                        value = nameInput,
                                        onValueChange = { if (it.length <= 16) nameInput = it },
                                        singleLine = true,
                                        textStyle = type.bodyCompact.copy(color = colors.ink),
                                        cursorBrush = SolidColor(colors.accent),
                                        decorationBox = { inner ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                                            ) {
                                                if (nameInput.isEmpty()) Text("OPERATOR", style = type.microLabel, color = colors.inkDim)
                                                inner()
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    TuiBtn(
                                        label = "SAVE",
                                        minHeight = 36.dp,
                                        variant = TuiBtnVariant.ACCENT,
                                        onClick = {
                                            appViewModel.setUserName(nameInput, markOnboarded = true)
                                            appViewModel.showToast("OPERATOR → ${nameInput.ifBlank { "OPERATOR" }.uppercase()}")
                                        }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "AVATAR GLYPH PRESET", style = type.microLabel, color = colors.inkDim)
                            Text(
                                text = "[ RANDOMIZE ]",
                                style = type.microLabel,
                                color = colors.accentText,
                                modifier = Modifier.clickable { appViewModel.randomizeAvatarSeed() }
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            (0 until 12).forEach { presetIdx ->
                                val selected = settings.avatarPreset == presetIdx
                                Box(
                                    modifier = Modifier
                                        .border(
                                            if (selected) 2.dp else 1.dp,
                                            if (selected) colors.accent else colors.line,
                                            RoundedCornerShape(2.dp)
                                        )
                                        .clickable { appViewModel.setAvatarPreset(presetIdx) }
                                        .padding(2.dp)
                                ) {
                                    PixelIdenticonAvatar(
                                        name = nameInput.ifBlank { "OP" },
                                        preset = presetIdx,
                                        seed = settings.avatarSeed,
                                        size = 34.dp
                                    )
                                }
                            }
                        }

                        TuiToggleRow(
                            label = "TIME-OF-DAY GREETING",
                            hint = "SHOW DYNAMIC HEADER SALUTATION",
                            checked = settings.greetingEnabled,
                            onCheckedChange = { appViewModel.setGreetingEnabled(it) },
                            testTag = "toggle_greeting"
                        )

                        Text(text = "HERO NAME FONT", style = type.microLabel, color = colors.inkDim)
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            NameFontOption.entries.forEach { nFont ->
                                val active = settings.nameFontOption == nFont
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (active) colors.selBg else colors.bg, RoundedCornerShape(2.dp))
                                        .border(1.dp, if (active) colors.selBg else colors.line, RoundedCornerShape(2.dp))
                                        .clickable { appViewModel.setNameFont(nFont) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${if (active) "▸ " else "  "}${nFont.displayName.uppercase()}",
                                        style = type.microLabel,
                                        color = if (active) colors.selFg else colors.ink
                                    )
                                    Text(
                                        text = "HEY, ${nameInput.ifBlank { "USER" }.take(8).uppercase()}_",
                                        style = type.bodyCompact.copy(
                                            fontFamily = nFont.toFontFamily(),
                                            fontSize = 14.sp
                                        ),
                                        color = if (active) colors.selSub else colors.accentText
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 1. THEME PALETTE
            item(key = "sec_theme") {
                TuiPanel(title = "THEME PALETTE") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.bg, RoundedCornerShape(2.dp))
                                .border(1.dp, colors.ink, RoundedCornerShape(2.dp))
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(text = "PREVIEW // ${settings.themeMode.label}", style = type.microLabel, color = colors.accentText)
                                Text(text = "Sample card ink & contrast check", style = type.bodyCompact, color = colors.ink)
                            }
                            TuiBtn(label = "BTN", onClick = {}, minHeight = 32.dp, variant = TuiBtnVariant.ACCENT)
                        }

                        AppThemeMode.entries.forEach { mode ->
                            val active = settings.themeMode == mode
                            val swatch = when (mode) {
                                AppThemeMode.PAPER -> PaperTuiColors
                                AppThemeMode.INK -> InkTuiColors
                                AppThemeMode.BLUEPRINT -> BlueprintTuiColors
                                AppThemeMode.PHOSPHOR -> PhosphorTuiColors
                                AppThemeMode.AMBER -> AmberTuiColors
                                AppThemeMode.SLATE -> SlateTuiColors
                                AppThemeMode.SAKURA -> SakuraTuiColors
                                AppThemeMode.CONCRETE -> ConcreteTuiColors
                                AppThemeMode.SYSTEM -> colors
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (active) colors.selBg else colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, if (active) colors.selBg else colors.line, RoundedCornerShape(2.dp))
                                    .clickable { appViewModel.setTheme(mode) }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Box(Modifier.size(14.dp).background(swatch.bg).border(1.dp, colors.line))
                                        Box(Modifier.size(14.dp).background(swatch.ink).border(1.dp, colors.line))
                                        Box(Modifier.size(14.dp).background(swatch.accent).border(1.dp, colors.line))
                                    }
                                    Text(
                                        text = mode.label,
                                        style = type.bodyCompact,
                                        color = if (active) colors.selFg else colors.ink
                                    )
                                }
                                if (active) {
                                    Text(text = "[ACTIVE]", style = type.microLabel, color = colors.selSub)
                                }
                            }
                        }
                    }
                }
            }

            // 2. FONT FAMILY & SIZE
            item(key = "sec_font") {
                TuiPanel(title = "FONT FAMILY") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppFontOption.entries.forEach { font ->
                            val active = settings.fontOption == font
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (active) colors.selBg else colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, if (active) colors.selBg else colors.line, RoundedCornerShape(2.dp))
                                    .clickable { appViewModel.setFont(font) }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${if (active) "▸ " else "  "}${font.displayName} ${font.licenseTag}${if (font.isDefault) " [DEFAULT]" else ""}",
                                    style = type.bodyCompact.copy(fontFamily = font.toFontFamily()),
                                    color = if (active) colors.selFg else colors.ink
                                )
                                Text(
                                    text = "Aa 01",
                                    style = type.microLabel.copy(fontFamily = font.toFontFamily()),
                                    color = if (active) colors.selSub else colors.inkDim
                                )
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        Text(text = "FONT SIZE", style = type.microLabel, color = colors.inkDim)
                        TuiSegmented(
                            options = FontSizeScale.entries.map { it.label },
                            selectedIndex = FontSizeScale.entries.indexOf(settings.fontSizeScale).coerceAtLeast(0),
                            onSelect = { idx -> appViewModel.setFontSize(FontSizeScale.entries[idx]) }
                        )
                    }
                }
            }

            // 3. SOURCES & REGISTRY
            item(key = "sec_sources") {
                val orderedSources = (settings.providerOrder + AnimeSource.entries).distinct()
                TuiPanel(
                    title = "SOURCES & REGISTRY",
                    trailingHeader = {
                        Text(
                            text = "[ RE-PING ]",
                            style = type.microLabel,
                            color = colors.accentText,
                            modifier = Modifier.clickable { appViewModel.repingSources() }
                        )
                    }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "PRIMARY CATALOG SOURCES (ORDER = FALLBACK PRIORITY)",
                            style = type.microLabel,
                            color = colors.inkDim
                        )

                        orderedSources.forEachIndexed { idx, src ->
                            val cfg = ProviderRegistry.getConfig(src)
                            val isEnabled = settings.isProviderEnabled(src)
                            val isPrimary = settings.primarySource == src
                            val info = serverHealth[src]
                            val healthTag = when (info?.status) {
                                SourceStatus.OK -> info.latencyMs?.let { "OK ${it}ms" } ?: "OK"
                                SourceStatus.SLOW -> info.latencyMs?.let { "SLOW ${it}ms" } ?: "SLOW"
                                SourceStatus.DEGRADED -> "DEGRADED"
                                SourceStatus.DOWN -> "DOWN"
                                else -> "…"
                            }
                            val healthColor = when (info?.status) {
                                SourceStatus.OK -> colors.ok
                                SourceStatus.SLOW, SourceStatus.DEGRADED -> colors.warn
                                SourceStatus.DOWN -> colors.err
                                else -> colors.inkDim
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(
                                        width = if (isPrimary) 1.5.dp else 1.dp,
                                        color = if (isPrimary) colors.accent else colors.line,
                                        shape = RoundedCornerShape(2.dp)
                                    )
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "[${cfg.shortCode}] ${cfg.label}",
                                                style = type.microLabel,
                                                color = if (isEnabled) colors.ink else colors.inkDim
                                            )
                                            if (isPrimary) {
                                                Text(
                                                    text = "PRIMARY",
                                                    style = type.microLabel,
                                                    color = colors.onAccent,
                                                    modifier = Modifier
                                                        .background(colors.accent, RoundedCornerShape(2.dp))
                                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "HEALTH: $healthTag · LIMIT ${cfg.perSecond}/s",
                                            style = type.microLabel,
                                            color = healthColor
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "[↑]",
                                            style = type.microLabel,
                                            color = if (idx > 0) colors.ink else colors.inkDim.copy(alpha = 0.35f),
                                            modifier = Modifier
                                                .clickable(enabled = idx > 0) { appViewModel.moveProviderOrder(src, -1) }
                                                .padding(4.dp)
                                        )
                                        Text(
                                            text = "[↓]",
                                            style = type.microLabel,
                                            color = if (idx < orderedSources.lastIndex) colors.ink else colors.inkDim.copy(alpha = 0.35f),
                                            modifier = Modifier
                                                .clickable(enabled = idx < orderedSources.lastIndex) { appViewModel.moveProviderOrder(src, 1) }
                                                .padding(4.dp)
                                        )
                                    }
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    cfg.capabilities.forEach { cap ->
                                        Text(
                                            text = cap.badge,
                                            style = type.microLabel,
                                            color = colors.inkDim,
                                            modifier = Modifier
                                                .background(colors.surface2, RoundedCornerShape(2.dp))
                                                .border(1.dp, colors.line.copy(alpha = 0.5f), RoundedCornerShape(2.dp))
                                                .padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    TuiBtn(
                                        label = if (isPrimary) "ACTIVE" else "USE",
                                        enabled = isEnabled && !isPrimary,
                                        minHeight = 36.dp,
                                        variant = if (isPrimary) TuiBtnVariant.ACCENT else TuiBtnVariant.OUTLINE,
                                        onClick = { appViewModel.setPrimarySource(src) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    TuiBtn(
                                        label = "TEST",
                                        loading = singleProviderTesting == src,
                                        minHeight = 36.dp,
                                        variant = TuiBtnVariant.OUTLINE,
                                        onClick = { appViewModel.testProvider(src) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("test_provider_${cfg.shortCode.lowercase()}")
                                    )
                                    TuiBtn(
                                        label = if (isEnabled) "ENABLED" else "DISABLED",
                                        minHeight = 36.dp,
                                        variant = if (isEnabled) TuiBtnVariant.SOLID else TuiBtnVariant.OUTLINE,
                                        onClick = { appViewModel.setProviderEnabled(src, !isEnabled) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        // Extra Enrichment Providers (AnimeThemes + trace.moe)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface2.copy(alpha = 0.5f), RoundedCornerShape(2.dp))
                                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(text = "ENRICHMENT SOURCES (NO API KEY / NO LOGIN)", style = type.microLabel, color = colors.ink)
                            ProviderRegistry.getExtraProviders().forEach { extra ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = "[${extra.shortCode}] ${extra.label}", style = type.microLabel, color = colors.accentText)
                                    Text(
                                        text = extra.capabilities.joinToString("/") { it.badge },
                                        style = type.microLabel,
                                        color = colors.inkDim
                                    )
                                }
                            }
                        }

                        // Collapsible Custom Base URLs
                        TuiPanel(
                            title = "ADVANCED: CUSTOM BASE URLS",
                            collapsible = true,
                            initiallyExpanded = false
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                orderedSources.forEach { src ->
                                    val cfg = ProviderRegistry.getConfig(src)
                                    val draft = baseUrlDrafts[src].orEmpty()
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = "${cfg.shortCode} // DEFAULT: ${cfg.defaultBaseUrl}",
                                            style = type.microLabel,
                                            color = colors.inkDim
                                        )
                                        BasicTextField(
                                            value = draft,
                                            onValueChange = { baseUrlDrafts[src] = it },
                                            singleLine = true,
                                            textStyle = type.bodyCompact.copy(color = colors.ink),
                                            cursorBrush = SolidColor(colors.accent),
                                            decorationBox = { inner ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(colors.bg, RoundedCornerShape(2.dp))
                                                        .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                                        .padding(horizontal = 8.dp, vertical = 7.dp)
                                                ) {
                                                    if (draft.isEmpty()) {
                                                        Text(cfg.defaultBaseUrl, style = type.microLabel, color = colors.inkDim)
                                                    }
                                                    inner()
                                                }
                                            }
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            TuiBtn(
                                                label = "SAVE",
                                                minHeight = 34.dp,
                                                variant = TuiBtnVariant.ACCENT,
                                                onClick = { appViewModel.setCustomBaseUrl(src, draft) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            TuiBtn(
                                                label = "RESET",
                                                minHeight = 34.dp,
                                                variant = TuiBtnVariant.OUTLINE,
                                                onClick = {
                                                    baseUrlDrafts[src] = ""
                                                    appViewModel.setCustomBaseUrl(src, "")
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Text(text = "TITLE LANGUAGE", style = type.microLabel, color = colors.inkDim)
                        TuiSegmented(
                            options = TitleLanguage.entries.map { it.label },
                            selectedIndex = TitleLanguage.entries.indexOf(settings.titleLanguage).coerceAtLeast(0),
                            onSelect = { idx -> appViewModel.setTitleLang(TitleLanguage.entries[idx]) }
                        )

                        TuiToggleRow(
                            label = "FALLBACK CHAIN",
                            hint = "AUTO NEXT ENABLED SOURCE ON ERROR/EMPTY",
                            checked = settings.fallbackChain,
                            onCheckedChange = { appViewModel.setFallbackChain(it) },
                            testTag = "toggle_fallback_chain"
                        )
                        TuiToggleRow(
                            label = "SHOW ADULT CONTENT (18+)",
                            hint = "OFF BY DEFAULT · REQUIRES CONFIRMATION",
                            checked = settings.showAdult,
                            onCheckedChange = { next ->
                                if (!next) appViewModel.setShowAdult(false)
                                else adultConfirmOpen = true
                            },
                            testTag = "toggle_show_adult"
                        )
                        TuiToggleRow(
                            label = "BLUR EXPLICIT POSTERS",
                            hint = "TAP TO REVEAL 18+ COVERS PER SESSION",
                            checked = settings.blurExplicitPosters,
                            onCheckedChange = { appViewModel.setBlurExplicitPosters(it) },
                            testTag = "toggle_blur_explicit"
                        )
                    }
                }
            }

            // 4. HOME LAYOUT CUSTOMIZATION
            item(key = "sec_layout") {
                TuiPanel(
                    title = "HOME LAYOUT & SECTIONS",
                    trailingHeader = {
                        Text(
                            text = "[ RESET ]",
                            style = type.microLabel,
                            color = colors.accentText,
                            modifier = Modifier.clickable { appViewModel.resetHomeLayout() }
                        )
                    }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        settings.homeSections.forEachIndexed { idx, sec ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (sec.visible) "[✓]" else "[ ]",
                                    style = type.microLabel,
                                    color = if (sec.visible) colors.accentText else colors.inkDim,
                                    modifier = Modifier.clickable {
                                        val updated = settings.homeSections.toMutableList()
                                        updated[idx] = sec.copy(visible = !sec.visible)
                                        appViewModel.setHomeSections(updated)
                                    }
                                )
                                Text(
                                    text = sec.id.defaultTitle,
                                    style = type.microLabel,
                                    color = if (sec.visible) colors.ink else colors.inkDim,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "[↑]",
                                    style = type.microLabel,
                                    color = if (idx > 0) colors.ink else colors.inkDim.copy(alpha = 0.35f),
                                    modifier = Modifier.clickable(enabled = idx > 0) {
                                        val updated = settings.homeSections.toMutableList()
                                        val item = updated.removeAt(idx)
                                        updated.add(idx - 1, item)
                                        appViewModel.setHomeSections(updated)
                                    }
                                )
                                Text(
                                    text = "[↓]",
                                    style = type.microLabel,
                                    color = if (idx < settings.homeSections.lastIndex) colors.ink else colors.inkDim.copy(alpha = 0.35f),
                                    modifier = Modifier.clickable(enabled = idx < settings.homeSections.lastIndex) {
                                        val updated = settings.homeSections.toMutableList()
                                        val item = updated.removeAt(idx)
                                        updated.add(idx + 1, item)
                                        appViewModel.setHomeSections(updated)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 5. DISPLAY & TACTILE FX
            item(key = "sec_fx") {
                TuiPanel(title = "DISPLAY & TACTILE FX") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(text = "POSTER FX", style = type.microLabel, color = colors.inkDim)
                        TuiSegmented(
                            options = PosterFxMode.entries.map { it.label },
                            selectedIndex = PosterFxMode.entries.indexOf(settings.posterFx).coerceAtLeast(0),
                            onSelect = { idx -> appViewModel.setPosterFx(PosterFxMode.entries[idx]) }
                        )

                        Text(text = "DEFAULT VIEW", style = type.microLabel, color = colors.inkDim)
                        TuiSegmented(
                            options = ViewMode.entries.map { it.label },
                            selectedIndex = ViewMode.entries.indexOf(settings.defaultViewMode).coerceAtLeast(0),
                            onSelect = { idx -> appViewModel.setDefaultViewMode(ViewMode.entries[idx]) }
                        )

                        TuiToggleRow(
                            label = "FILM GRAIN OVERLAY",
                            hint = "SUBTLE ANALOG PAPER TEXTURE",
                            checked = settings.grainEnabled,
                            onCheckedChange = { appViewModel.setGrain(it) },
                            testTag = "toggle_grain"
                        )
                        TuiToggleRow(
                            label = "SCANLINES (CRT)",
                            hint = "TERMINAL RASTER LINE OVERLAY",
                            checked = settings.scanlinesEnabled,
                            onCheckedChange = { appViewModel.setScanlines(it) },
                            testTag = "toggle_scanlines"
                        )
                        TuiToggleRow(
                            label = "TACTILE HAPTICS",
                            hint = "VIBRATION FEEDBACK ON CONTROLS",
                            checked = settings.hapticsEnabled,
                            onCheckedChange = { appViewModel.setHaptics(it) },
                            testTag = "toggle_haptics"
                        )
                    }
                }
            }

            // 6. NETWORK & DATA SAVER
            item(key = "sec_net") {
                val cacheMbText = String.format(Locale.US, "%.1f MB", imageCacheBytes / (1024.0 * 1024.0))
                val sessionMbText = String.format(Locale.US, "%.2f MB", sessionBytesUsed / (1024.0 * 1024.0))
                TuiPanel(title = "NETWORK & DATA SAVER") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "DATA SAVER", style = type.microLabel, color = colors.inkDim)
                            Text(
                                text = if (dataSaverActive) "[ ACTIVE ]" else "[ STANDARD ]",
                                style = type.microLabel,
                                color = if (dataSaverActive) colors.warn else colors.ok
                            )
                        }
                        TuiSegmented(
                            options = DataSaverMode.entries.map { it.label },
                            selectedIndex = DataSaverMode.entries.indexOf(settings.dataSaverMode).coerceAtLeast(0),
                            onSelect = { idx -> appViewModel.setDataSaverMode(DataSaverMode.entries[idx]) }
                        )

                        Text(text = "HD POSTERS", style = type.microLabel, color = colors.inkDim)
                        TuiSegmented(
                            options = HdPostersMode.entries.map { it.label },
                            selectedIndex = HdPostersMode.entries.indexOf(settings.hdPostersMode).coerceAtLeast(0),
                            onSelect = { idx -> appViewModel.setHdPostersMode(HdPostersMode.entries[idx]) }
                        )

                        TuiToggleRow(
                            label = "TAP-TO-LOAD IMAGES",
                            hint = "WHEN DATA SAVER IS ON",
                            checked = settings.tapToLoadImages,
                            onCheckedChange = { appViewModel.setTapToLoadImages(it) },
                            testTag = "toggle_tap_to_load"
                        )

                        Text(text = "IMAGE CACHE CAP (LRU)", style = type.microLabel, color = colors.inkDim)
                        val cacheCaps = listOf(50, 120, 250, 500)
                        TuiSegmented(
                            options = cacheCaps.map { "$it MB" },
                            selectedIndex = cacheCaps.indexOf(settings.imageCacheMb).coerceAtLeast(1),
                            onSelect = { idx -> appViewModel.setImageCacheMb(cacheCaps[idx]) }
                        )

                        TuiDottedDivider()

                        TuiKVTable(
                            rows = listOf(
                                "IMAGE CACHE" to "$cacheMbText / ${settings.imageCacheMb} MB",
                                "DATA USED THIS SESSION" to sessionMbText
                            )
                        )
                        TuiBtn(
                            label = "CLEAR IMAGES",
                            onClick = { appViewModel.clearImageCache() },
                            variant = TuiBtnVariant.OUTLINE,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // 7. DATA & STORAGE
            item(key = "sec_data") {
                TuiPanel(title = "DATA & STORAGE") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TuiBtn(label = "EXPORT JSON", onClick = onTriggerExportJson, modifier = Modifier.weight(1f))
                            TuiBtn(label = "EXPORT MAL XML", onClick = onTriggerExportXml, modifier = Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TuiBtn(label = "IMPORT JSON", onClick = onTriggerImportJson, modifier = Modifier.weight(1f))
                            TuiBtn(label = "CLEAR API CACHE", onClick = { appViewModel.clearCache() }, modifier = Modifier.weight(1f))
                        }
                        TuiBtn(
                            label = "RESET ALL DATA",
                            onClick = {
                                resetTypedText = ""
                                resetConfirmStep = 1
                            },
                            variant = TuiBtnVariant.OUTLINE,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    if (adultConfirmOpen) {
        TuiBottomSheet(title = "CONFIRM 18+ CONTENT", onDismiss = { adultConfirmOpen = false }) {
            Text(
                text = "I AM 18 OR OLDER. Enable adult/18+ titles across search, browse filters, and recommendations?",
                style = type.body,
                color = colors.ink
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TuiBtn(label = "CANCEL", onClick = { adultConfirmOpen = false }, modifier = Modifier.weight(1f))
                TuiBtn(
                    label = "CONFIRM",
                    onClick = {
                        appViewModel.setShowAdult(true)
                        adultConfirmOpen = false
                    },
                    variant = TuiBtnVariant.ACCENT,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (resetConfirmStep > 0) {
        TuiBottomSheet(
            title = if (resetConfirmStep == 1) "RESET DATA // STEP 1/2" else "FINAL CONFIRMATION // STEP 2/2",
            onDismiss = { resetConfirmStep = 0 }
        ) {
            Text(
                text = if (resetConfirmStep == 1) {
                    "This will permanently delete your entire anime library, activity logs, cached API responses, and preferences."
                } else {
                    "Type RESET below to confirm wiping all local data permanently."
                },
                style = type.body,
                color = colors.err
            )
            if (resetConfirmStep == 2) {
                BasicTextField(
                    value = resetTypedText,
                    onValueChange = { resetTypedText = it },
                    singleLine = true,
                    textStyle = type.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.err),
                    decorationBox = { inner ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.bg, RoundedCornerShape(2.dp))
                                .border(1.dp, colors.err, RoundedCornerShape(2.dp))
                                .padding(horizontal = 10.dp, vertical = 9.dp)
                        ) {
                            if (resetTypedText.isEmpty()) Text("type RESET", style = type.microLabel, color = colors.inkDim)
                            inner()
                        }
                    }
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TuiBtn(label = "CANCEL", onClick = { resetConfirmStep = 0 }, modifier = Modifier.weight(1f))
                TuiBtn(
                    label = if (resetConfirmStep == 1) "CONTINUE" else "WIPE EVERYTHING",
                    enabled = resetConfirmStep == 1 || resetTypedText.trim().equals("RESET", ignoreCase = true),
                    onClick = {
                        if (resetConfirmStep == 1) {
                            resetConfirmStep = 2
                        } else {
                            appViewModel.resetApp()
                            resetConfirmStep = 0
                        }
                    },
                    variant = TuiBtnVariant.ACCENT,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
