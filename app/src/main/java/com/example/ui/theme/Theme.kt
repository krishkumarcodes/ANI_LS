package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.model.AppSettings
import com.example.data.model.AppThemeMode
import com.example.data.model.NetworkStatusState

val LocalTuiColors = staticCompositionLocalOf { PaperTuiColors }
val LocalTuiTypography = staticCompositionLocalOf {
    createTuiTypography(com.example.data.model.AppFontOption.GEIST_MONO, 1.0f)
}
val LocalAppSettings = staticCompositionLocalOf { AppSettings() }
val LocalNetworkStatus = staticCompositionLocalOf { NetworkStatusState() }

private val TuiShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(2.dp),
    large = RoundedCornerShape(2.dp),
    extraLarge = RoundedCornerShape(2.dp)
)

fun resolveTuiColors(themeMode: AppThemeMode, systemDark: Boolean): TuiColors = when (themeMode) {
    AppThemeMode.SYSTEM -> if (systemDark) InkTuiColors else PaperTuiColors
    AppThemeMode.PAPER -> PaperTuiColors
    AppThemeMode.INK -> InkTuiColors
    AppThemeMode.BLUEPRINT -> BlueprintTuiColors
    AppThemeMode.PHOSPHOR -> PhosphorTuiColors
    AppThemeMode.AMBER -> AmberTuiColors
    AppThemeMode.SLATE -> SlateTuiColors
    AppThemeMode.SAKURA -> SakuraTuiColors
    AppThemeMode.CONCRETE -> ConcreteTuiColors
}

@Composable
fun AniLsTheme(
    settings: AppSettings = AppSettings(),
    networkStatus: NetworkStatusState = NetworkStatusState(),
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val tuiColors = resolveTuiColors(settings.themeMode, systemDark)
    val tuiType = createTuiTypography(settings.fontOption, settings.fontSizeScale.multiplier)

    val m3Scheme = if (tuiColors.isDark) {
        darkColorScheme(
            primary = tuiColors.accent,
            onPrimary = tuiColors.onAccent,
            secondary = tuiColors.ink,
            onSecondary = tuiColors.bg,
            background = tuiColors.bg,
            onBackground = tuiColors.ink,
            surface = tuiColors.surface,
            onSurface = tuiColors.ink,
            surfaceVariant = tuiColors.surface2,
            onSurfaceVariant = tuiColors.inkDim,
            outline = tuiColors.line,
            error = tuiColors.err
        )
    } else {
        lightColorScheme(
            primary = tuiColors.accent,
            onPrimary = tuiColors.onAccent,
            secondary = tuiColors.ink,
            onSecondary = tuiColors.bg,
            background = tuiColors.bg,
            onBackground = tuiColors.ink,
            surface = tuiColors.surface,
            onSurface = tuiColors.ink,
            surfaceVariant = tuiColors.surface2,
            onSurfaceVariant = tuiColors.inkDim,
            outline = tuiColors.line,
            error = tuiColors.err
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            runCatching {
                val window = (view.context as? Activity)?.window
                if (window != null) {
                    @Suppress("DEPRECATION")
                    window.statusBarColor = tuiColors.bg.toArgb()
                    @Suppress("DEPRECATION")
                    window.navigationBarColor = tuiColors.surface.toArgb()
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !tuiColors.isDark
                        isAppearanceLightNavigationBars = !tuiColors.isDark
                    }
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalTuiColors provides tuiColors,
        LocalTuiTypography provides tuiType,
        LocalAppSettings provides settings,
        LocalNetworkStatus provides networkStatus
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = tuiType.materialTypography,
            shapes = TuiShapes,
            content = content
        )
    }
}

object TuiTheme {
    val colors: TuiColors
        @Composable get() = LocalTuiColors.current
    val type: TuiTypography
        @Composable get() = LocalTuiTypography.current
    val settings: AppSettings
        @Composable get() = LocalAppSettings.current
    val network: NetworkStatusState
        @Composable get() = LocalNetworkStatus.current
    val isDataSaverActive: Boolean
        @Composable get() = LocalAppSettings.current.resolveDataSaver(LocalNetworkStatus.current)
}
