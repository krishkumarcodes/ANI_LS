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
    val accent: Color,
    val accentSpot: Color,
    val onAccent: Color,
    val ok: Color,
    val warn: Color,
    val err: Color
)

enum class AppResolvedTheme {
    PAPER, INK, BLUEPRINT
}

val PaperTuiColors = TuiColors(
    themeId = AppResolvedTheme.PAPER,
    isDark = false,
    bg = Color(0xFFD8D3C4),
    surface = Color(0xFFE4E0D3),
    surface2 = Color(0xFFCBC6B6),
    ink = Color(0xFF1A1A17),
    inkDim = Color(0xFF5E5B50),
    line = Color(0xFF1A1A17).copy(alpha = 0.28f),
    gridLine = Color(0xFF1A1A17).copy(alpha = 0.08f),
    accent = Color(0xFFD2461C),
    accentSpot = Color(0xFFD2461C),
    onAccent = Color(0xFFF6F5F1),
    ok = Color(0xFF2F6B3A),
    warn = Color(0xFFA8741A),
    err = Color(0xFFB3261E)
)

val InkTuiColors = TuiColors(
    themeId = AppResolvedTheme.INK,
    isDark = true,
    bg = Color(0xFF0C0C0B),
    surface = Color(0xFF151513),
    surface2 = Color(0xFF1E1E1B),
    ink = Color(0xFFE7E4DA),
    inkDim = Color(0xFF8A877C),
    line = Color(0xFFE7E4DA).copy(alpha = 0.18f),
    gridLine = Color(0xFFE7E4DA).copy(alpha = 0.08f),
    accent = Color(0xFFE8D9A8),
    accentSpot = Color(0xFFD2461C),
    onAccent = Color(0xFF0C0C0B),
    ok = Color(0xFF7DB58A),
    warn = Color(0xFFD3A64B),
    err = Color(0xFFD9695F)
)

val BlueprintTuiColors = TuiColors(
    themeId = AppResolvedTheme.BLUEPRINT,
    isDark = false,
    bg = Color(0xFFECEBE6),
    surface = Color(0xFFF6F5F1),
    surface2 = Color(0xFFDEDDD6),
    ink = Color(0xFF1B1F4B),
    inkDim = Color(0xFF5A5F8A),
    line = Color(0xFF1B1F4B).copy(alpha = 0.30f),
    gridLine = Color(0xFF1B1F4B).copy(alpha = 0.08f),
    accent = Color(0xFF1B1F4B),
    accentSpot = Color(0xFFD2461C),
    onAccent = Color(0xFFF6F5F1),
    ok = Color(0xFF2F6B3A),
    warn = Color(0xFFA8741A),
    err = Color(0xFFB3261E)
)
