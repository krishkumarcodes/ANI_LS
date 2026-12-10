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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.example.ui.components.TuiPanel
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

private val SETTINGS_SECTIONS = listOf(
    "PROFILE" to 0,
    "THEME" to 1,
    "FONT" to 2,
    "SOURCES" to 3,
    "LAYOUT" to 4,
    "FX" to 5,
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

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var adultConfirmOpen by remember { mutableStateOf(false) }
    var resetConfirmStep by remember { mutableIntStateOf(0) }
    var resetTypedText by remember { mutableStateOf("") }
    var nameInput by remember(settings.userName) { mutableStateOf(settings.userName) }

    LaunchedEffect(Unit) {
        appViewModel.refreshImageCacheStats()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Sticky mini-index chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface2.copy(alpha = 0.65f))
                .border(1.dp, colors.line)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SETTINGS_SECTIONS.forEach { (lbl, idx) ->
                TuiChip(
                    label = lbl,
                    minHeight = 30.dp,
                    onClick = { scope.launch { listState.animateScrollToItem(idx) } }
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 0. PROFILE & NAME FONT
            item {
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

                        SettingsToggleRow(
                            label = "TIME-OF-DAY GREETING",
                            enabled = settings.greetingEnabled,
                            onToggle = { appViewModel.setGreetingEnabled(!settings.greetingEnabled) }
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
            item {
                TuiPanel(title = "THEME PALETTE") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Live mini-preview card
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
            item {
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "FONT SIZE", style = type.microLabel, color = colors.inkDim)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FontSizeScale.entries.forEach { sc ->
                                    TuiChip(
                                        label = sc.label,
                                        selected = settings.fontSizeScale == sc,
                                        onClick = { appViewModel.setFontSize(sc) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. SOURCES & LANGUAGE
            item {
                TuiPanel(title = "SOURCES & LANGUAGE") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "PRIMARY SOURCE", style = type.microLabel, color = colors.inkDim)
                            Text(
                                text = "[ RE-PING ]",
                                style = type.microLabel,
                                color = colors.accentText,
                                modifier = Modifier.clickable { appViewModel.repingSources() }
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AnimeSource.entries.forEach { src ->
                                val info = serverHealth[src]
                                val healthTag = when (info?.status) {
                                    SourceStatus.OK -> info.latencyMs?.let { "OK ${it}ms" } ?: "OK"
                                    SourceStatus.SLOW -> info.latencyMs?.let { "SLOW ${it}ms" } ?: "SLOW"
                                    SourceStatus.DEGRADED -> "DEGRADED"
                                    SourceStatus.DOWN -> "DOWN"
                                    else -> "…"
                                }
                                TuiChip(
                                    label = "${src.shortCode} · $healthTag",
                                    selected = settings.primarySource == src,
                                    onClick = { appViewModel.setPrimarySource(src) }
                                )
                            }
                        }

                        Text(text = "TITLE LANGUAGE", style = type.microLabel, color = colors.inkDim)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TitleLanguage.entries.forEach { lang ->
                                TuiChip(
                                    label = lang.label,
                                    selected = settings.titleLanguage == lang,
                                    onClick = { appViewModel.setTitleLang(lang) }
                                )
                            }
                        }

                        SettingsToggleRow(
                            label = "FALLBACK CHAIN (AUTO NEXT SRC)",
                            enabled = settings.fallbackChain,
                            onToggle = { appViewModel.setFallbackChain(!settings.fallbackChain) }
                        )
                        SettingsToggleRow(
                            label = "SHOW ADULT CONTENT (18+)",
                            enabled = settings.showAdult,
                            onToggle = {
                                if (settings.showAdult) appViewModel.setShowAdult(false)
                                else adultConfirmOpen = true
                            }
                        )
                    }
                }
            }

            // 4. HOME LAYOUT CUSTOMIZATION
            item {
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
            item {
                TuiPanel(title = "DISPLAY & TACTILE FX") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "POSTER FX", style = type.microLabel, color = colors.inkDim)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PosterFxMode.entries.forEach { fx ->
                                    TuiChip(
                                        label = fx.label,
                                        selected = settings.posterFx == fx,
                                        onClick = { appViewModel.setPosterFx(fx) }
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "DEFAULT VIEW", style = type.microLabel, color = colors.inkDim)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ViewMode.entries.forEach { vm ->
                                    TuiChip(
                                        label = vm.label,
                                        selected = settings.defaultViewMode == vm,
                                        onClick = { appViewModel.setDefaultViewMode(vm) }
                                    )
                                }
                            }
                        }

                        SettingsToggleRow("FILM GRAIN OVERLAY", settings.grainEnabled) {
                            appViewModel.setGrain(!settings.grainEnabled)
                        }
                        SettingsToggleRow("SCANLINES (CRT)", settings.scanlinesEnabled) {
                            appViewModel.setScanlines(!settings.scanlinesEnabled)
                        }
                        SettingsToggleRow("TACTILE HAPTICS", settings.hapticsEnabled) {
                            appViewModel.setHaptics(!settings.hapticsEnabled)
                        }
                    }
                }
            }

            // 6. NETWORK & DATA SAVER
            item {
                val cacheMbText = String.format(Locale.US, "%.1f", imageCacheBytes / (1024.0 * 1024.0))
                val sessionMbText = String.format(Locale.US, "%.2f", sessionBytesUsed / (1024.0 * 1024.0))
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
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DataSaverMode.entries.forEach { mode ->
                                TuiChip(
                                    label = mode.label,
                                    selected = settings.dataSaverMode == mode,
                                    onClick = { appViewModel.setDataSaverMode(mode) }
                                )
                            }
                        }

                        Text(text = "HD POSTERS", style = type.microLabel, color = colors.inkDim)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            HdPostersMode.entries.forEach { mode ->
                                TuiChip(
                                    label = mode.label,
                                    selected = settings.hdPostersMode == mode,
                                    onClick = { appViewModel.setHdPostersMode(mode) }
                                )
                            }
                        }

                        SettingsToggleRow(
                            label = "TAP-TO-LOAD IMAGES (UNDER DATA SAVER)",
                            enabled = settings.tapToLoadImages,
                            onToggle = { appViewModel.setTapToLoadImages(!settings.tapToLoadImages) }
                        )

                        Text(text = "IMAGE CACHE CAP (LRU)", style = type.microLabel, color = colors.inkDim)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(50, 120, 250, 500).forEach { mb ->
                                TuiChip(
                                    label = "$mb MB",
                                    selected = settings.imageCacheMb == mb,
                                    onClick = { appViewModel.setImageCacheMb(mb) }
                                )
                            }
                        }

                        TuiDottedDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "CACHE: $cacheMbText MB / ${settings.imageCacheMb} MB",
                                    style = type.microLabel,
                                    color = colors.ink
                                )
                                Text(
                                    text = "DATA USED THIS SESSION: $sessionMbText MB",
                                    style = type.microLabel,
                                    color = colors.inkDim
                                )
                            }
                            TuiBtn(
                                label = "CLEAR IMAGES",
                                onClick = { appViewModel.clearImageCache() },
                                variant = TuiBtnVariant.OUTLINE
                            )
                        }
                    }
                }
            }

            // 7. DATA & STORAGE
            item {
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
                text = "Enable adult/18+ titles in search and browse results? You confirm you are of legal age.",
                style = type.body,
                color = colors.ink
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TuiBtn(label = "CANCEL", onClick = { adultConfirmOpen = false }, modifier = Modifier.weight(1f))
                TuiBtn(
                    label = "ENABLE 18+",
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

@Composable
private fun SettingsToggleRow(label: String, enabled: Boolean, onToggle: () -> Unit) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.bg, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = type.microLabel, color = colors.ink)
        Text(
            text = if (enabled) "[ ON ]" else "[ OFF ]",
            style = type.microLabel,
            color = if (enabled) colors.accentText else colors.inkDim
        )
    }
}
