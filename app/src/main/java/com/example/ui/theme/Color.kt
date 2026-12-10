package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class TuiColors(
    val themeId: AppResolvedTheme,
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val ink: Color,
    val inkDim: Color,
    val line: Color,
    val gridLine: Color,
    val grainAlpha: Float,
    val accent: Color,        // fills, active borders, bars
    val accentText: Color,    // small text & inline badges (>= 4.5:1 on bg & surface)
    val accentSpot: Color,
    val onAccent: Color,      // text painted on top of `accent` fills
    val selBg: Color,         // selected / inverted row background
    val selFg: Color,         // selected / inverted primary text (>= 4.5:1 on selBg)
    val selSub: Color,        // selected / inverted secondary text (>= 4.5:1 on selBg)
    val ok: Color,
    val warn: Color,
    val err: Color
)

enum class AppResolvedTheme {
    PAPER,
    INK,
    BLUEPRINT,
    PHOSPHOR,
    AMBER,
    SLATE,
    SAKURA,
    CONCRETE;

    fun colors(): TuiColors = when (this) {
        PAPER -> PaperTuiColors
        INK -> InkTuiColors
        BLUEPRINT -> BlueprintTuiColors
        PHOSPHOR -> PhosphorTuiColors
        AMBER -> AmberTuiColors
        SLATE -> SlateTuiColors
        SAKURA -> SakuraTuiColors
        CONCRETE -> ConcreteTuiColors
    }
}

val PaperTuiColors = TuiColors(
    themeId = AppResolvedTheme.PAPER,
    isDark = false,
    bg = Color(0xFFD8D3C4),
    surface = Color(0xFFE4E0D3),
    surface2 = Color(0xFFCBC6B6),
    ink = Color(0xFF1A1A17),
    inkDim = Color(0xFF535045),
    line = Color(0xFF1A1A17).copy(alpha = 0.28f),
    gridLine = Color(0xFF1A1A17).copy(alpha = 0.08f),
    grainAlpha = 0.045f,
    accent = Color(0xFFC63D14),
    accentText = Color(0xFFA3300D),
    accentSpot = Color(0xFFC63D14),
    onAccent = Color(0xFFFFFFFF),
    selBg = Color(0xFF1A1A17),
    selFg = Color(0xFFD8D3C4),
    selSub = Color(0xFFD8D3C4).copy(alpha = 0.78f),
    ok = Color(0xFF25592E),
    warn = Color(0xFF7B540D),
    err = Color(0xFF9F1F18)
)

val InkTuiColors = TuiColors(
    themeId = AppResolvedTheme.INK,
    isDark = true,
    bg = Color(0xFF0C0C0B),
    surface = Color(0xFF151513),
    surface2 = Color(0xFF1E1E1B),
    ink = Color(0xFFE7E4DA),
    inkDim = Color(0xFF959287),
    line = Color(0xFFE7E4DA).copy(alpha = 0.18f),
    gridLine = Color(0xFFE7E4DA).copy(alpha = 0.08f),
    grainAlpha = 0.035f,
    accent = Color(0xFFE8D9A8),
    accentText = Color(0xFFE8D9A8),
    accentSpot = Color(0xFFD2461C),
    onAccent = Color(0xFF0C0C0B),
    selBg = Color(0xFFE7E4DA),
    selFg = Color(0xFF0C0C0B),
    selSub = Color(0xFF0C0C0B).copy(alpha = 0.76f),
    ok = Color(0xFF7DB58A),
    warn = Color(0xFFD3A64B),
    err = Color(0xFFE07A70)
)

val BlueprintTuiColors = TuiColors(
    themeId = AppResolvedTheme.BLUEPRINT,
    isDark = false,
    bg = Color(0xFFECEBE6),
    surface = Color(0xFFF6F5F1),
    surface2 = Color(0xFFDEDDD6),
    ink = Color(0xFF1B1F4B),
    inkDim = Color(0xFF535882),
    line = Color(0xFF1B1F4B).copy(alpha = 0.30f),
    gridLine = Color(0xFF1B1F4B).copy(alpha = 0.08f),
    grainAlpha = 0.035f,
    accent = Color(0xFF1B1F4B),
    accentText = Color(0xFF1B1F4B),
    accentSpot = Color(0xFFA93412),
    onAccent = Color(0xFFF6F5F1),
    selBg = Color(0xFF1B1F4B),
    selFg = Color(0xFFECEBE6),
    selSub = Color(0xFFECEBE6).copy(alpha = 0.78f),
    ok = Color(0xFF285F32),
    warn = Color(0xFF7D560E),
    err = Color(0xFFA62119)
)

val PhosphorTuiColors = TuiColors(
    themeId = AppResolvedTheme.PHOSPHOR,
    isDark = true,
    bg = Color(0xFF0B100D),
    surface = Color(0xFF121A15),
    surface2 = Color(0xFF1A241D),
    ink = Color(0xFFD5E3D3),
    inkDim = Color(0xFF869C8B),
    line = Color(0xFFD5E3D3).copy(alpha = 0.18f),
    gridLine = Color(0xFFD5E3D3).copy(alpha = 0.07f),
    grainAlpha = 0.035f,
    accent = Color(0xFF6FAF7E),
    accentText = Color(0xFF7FC08E),
    accentSpot = Color(0xFFD9A441),
    onAccent = Color(0xFF0B100D),
    selBg = Color(0xFFD5E3D3),
    selFg = Color(0xFF0B100D),
    selSub = Color(0xFF0B100D).copy(alpha = 0.76f),
    ok = Color(0xFF7DB58A),
    warn = Color(0xFFD3A64B),
    err = Color(0xFFE0776D)
)

val AmberTuiColors = TuiColors(
    themeId = AppResolvedTheme.AMBER,
    isDark = true,
    bg = Color(0xFF100D08),
    surface = Color(0xFF19150D),
    surface2 = Color(0xFF241E13),
    ink = Color(0xFFE8DCC0),
    inkDim = Color(0xFFA09376),
    line = Color(0xFFE8DCC0).copy(alpha = 0.18f),
    gridLine = Color(0xFFE8DCC0).copy(alpha = 0.07f),
    grainAlpha = 0.04f,
    accent = Color(0xFFD9A441),
    accentText = Color(0xFFE0AF50),
    accentSpot = Color(0xFFD9695F),
    onAccent = Color(0xFF100D08),
    selBg = Color(0xFFE8DCC0),
    selFg = Color(0xFF100D08),
    selSub = Color(0xFF100D08).copy(alpha = 0.76f),
    ok = Color(0xFF7DB58A),
    warn = Color(0xFFD3A64B),
    err = Color(0xFFE0776D)
)

val SlateTuiColors = TuiColors(
    themeId = AppResolvedTheme.SLATE,
    isDark = true,
    bg = Color(0xFF0E1116),
    surface = Color(0xFF151A21),
    surface2 = Color(0xFF1D232C),
    ink = Color(0xFFD8DEE6),
    inkDim = Color(0xFF8893A0),
    line = Color(0xFFD8DEE6).copy(alpha = 0.18f),
    gridLine = Color(0xFFD8DEE6).copy(alpha = 0.07f),
    grainAlpha = 0.03f,
    accent = Color(0xFF7FA6D6),
    accentText = Color(0xFF8CB3E2),
    accentSpot = Color(0xFFD3A64B),
    onAccent = Color(0xFF0E1116),
    selBg = Color(0xFFD8DEE6),
    selFg = Color(0xFF0E1116),
    selSub = Color(0xFF0E1116).copy(alpha = 0.76f),
    ok = Color(0xFF7DB58A),
    warn = Color(0xFFD3A64B),
    err = Color(0xFFE0776D)
)

val SakuraTuiColors = TuiColors(
    themeId = AppResolvedTheme.SAKURA,
    isDark = false,
    bg = Color(0xFFE9DDD6),
    surface = Color(0xFFF2E9E3),
    surface2 = Color(0xFFDCCDC5),
    ink = Color(0xFF2A1D1F),
    inkDim = Color(0xFF665654),
    line = Color(0xFF2A1D1F).copy(alpha = 0.28f),
    gridLine = Color(0xFF2A1D1F).copy(alpha = 0.07f),
    grainAlpha = 0.04f,
    accent = Color(0xFFB5384F),
    accentText = Color(0xFF9C2C41),
    accentSpot = Color(0xFFB5384F),
    onAccent = Color(0xFFF9F3F0),
    selBg = Color(0xFF2A1D1F),
    selFg = Color(0xFFE9DDD6),
    selSub = Color(0xFFE9DDD6).copy(alpha = 0.78f),
    ok = Color(0xFF275C30),
    warn = Color(0xFF82580E),
    err = Color(0xFFA72119)
)

val ConcreteTuiColors = TuiColors(
    themeId = AppResolvedTheme.CONCRETE,
    isDark = false,
    bg = Color(0xFFCFCFCB),
    surface = Color(0xFFDCDCD8),
    surface2 = Color(0xFFBDBDB8),
    ink = Color(0xFF111111),
    inkDim = Color(0xFF4F4F4A),
    line = Color(0xFF111111).copy(alpha = 0.28f),
    gridLine = Color(0xFF111111).copy(alpha = 0.08f),
    grainAlpha = 0.045f,
    accent = Color(0xFFA9301F),
    accentText = Color(0xFF9A2B1B),
    accentSpot = Color(0xFFA9301F),
    onAccent = Color(0xFFF6F6F3),
    selBg = Color(0xFF111111),
    selFg = Color(0xFFCFCFCB),
    selSub = Color(0xFFCFCFCB).copy(alpha = 0.78f),
    ok = Color(0xFF25592E),
    warn = Color(0xFF7B540D),
    err = Color(0xFF9F1F18)
)

val ALL_SELECTABLE_PALETTES: List<TuiColors> = listOf(
    PaperTuiColors,
    InkTuiColors,
    BlueprintTuiColors,
    PhosphorTuiColors,
    AmberTuiColors,
    SlateTuiColors,
    SakuraTuiColors,
    ConcreteTuiColors
)
