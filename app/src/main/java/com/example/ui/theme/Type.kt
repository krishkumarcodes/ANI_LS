@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
package com.example.ui.theme

import android.os.Build
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AppFontOption
import com.example.data.model.NameFontOption

val DotoBoldFamily: FontFamily = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    FontFamily(
        Font(
            resId = R.font.doto,
            weight = FontWeight.Black,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(900),
                FontVariation.Setting("ROND", 100f)
            )
        )
    )
} else {
    FontFamily(Font(R.font.pixelify_sans, FontWeight.Bold))
}

val DotoHeavyFamily: FontFamily = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    FontFamily(
        Font(
            resId = R.font.doto,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(800),
                FontVariation.Setting("ROND", 100f)
            )
        )
    )
} else {
    FontFamily(Font(R.font.pixelify_sans, FontWeight.Bold))
}

val PixelifySansFamily: FontFamily = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    FontFamily(
        Font(
            resId = R.font.pixelify_sans,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700))
        )
    )
} else {
    FontFamily(Font(R.font.pixelify_sans, FontWeight.Bold))
}

val Tiny5Family = FontFamily(Font(R.font.tiny5, FontWeight.Normal))
val Jersey10Family = FontFamily(Font(R.font.jersey_10, FontWeight.Normal))
val SixtyfourFamily = FontFamily(Font(R.font.sixtyfour, FontWeight.Normal))

val DotGothicFontFamily = FontFamily(Font(R.font.dotgothic16, FontWeight.Normal))
val GeistMonoFamily = FontFamily(Font(R.font.geist_mono, FontWeight.Normal))
val JetBrainsMonoFamily = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))
val FragmentMonoFamily = FontFamily(Font(R.font.fragment_mono, FontWeight.Normal))
val IbmPlexMonoFamily = FontFamily(Font(R.font.ibm_plex_mono, FontWeight.Normal))
val SpaceMonoFamily = FontFamily(Font(R.font.space_mono, FontWeight.Normal))
val MartianMonoFamily = FontFamily(Font(R.font.martian_mono, FontWeight.Normal))
val SilkscreenFamily = FontFamily(Font(R.font.silkscreen, FontWeight.Normal))

fun AppFontOption.toFontFamily(): FontFamily = when (this) {
    AppFontOption.GEIST_MONO -> GeistMonoFamily
    AppFontOption.JETBRAINS_MONO -> JetBrainsMonoFamily
    AppFontOption.FRAGMENT_MONO -> FragmentMonoFamily
    AppFontOption.IBM_PLEX_MONO -> IbmPlexMonoFamily
    AppFontOption.SPACE_MONO -> SpaceMonoFamily
    AppFontOption.MARTIAN_MONO -> MartianMonoFamily
    AppFontOption.SILKSCREEN -> SilkscreenFamily
}

fun NameFontOption.toFontFamily(): FontFamily = when (this) {
    NameFontOption.DOTO_BLACK -> DotoBoldFamily
    NameFontOption.PIXELIFY_SANS -> PixelifySansFamily
    NameFontOption.TINY5 -> Tiny5Family
    NameFontOption.SILKSCREEN -> SilkscreenFamily
    NameFontOption.JERSEY_10 -> Jersey10Family
    NameFontOption.SIXTYFOUR -> SixtyfourFamily
}

data class TuiTypography(
    val display: TextStyle,
    val displayMedium: TextStyle,
    val h1: TextStyle,
    val h2: TextStyle,
    val body: TextStyle,
    val bodyCompact: TextStyle,
    val microLabel: TextStyle,
    val nativeTitle: TextStyle,
    val materialTypography: Typography
)

fun createTuiTypography(fontOption: AppFontOption, scale: Float): TuiTypography {
    val mono = fontOption.toFontFamily()
    val display = TextStyle(
        fontFamily = DotoBoldFamily,
        fontWeight = FontWeight.Black,
        fontSize = (42f * scale).sp,
        lineHeight = (44f * scale).sp,
        letterSpacing = 0.02.sp,
        fontFeatureSettings = "tnum"
    )
    val displayMedium = TextStyle(
        fontFamily = DotoHeavyFamily,
        fontWeight = FontWeight.Bold,
        fontSize = (28f * scale).sp,
        lineHeight = (30f * scale).sp,
        fontFeatureSettings = "tnum"
    )
    val h1 = TextStyle(
        fontFamily = mono,
        fontWeight = FontWeight.Medium,
        fontSize = (18f * scale).sp,
        lineHeight = (22f * scale).sp,
        letterSpacing = (0.72f).sp,
        fontFeatureSettings = "tnum"
    )
    val h2 = TextStyle(
        fontFamily = mono,
        fontWeight = FontWeight.Medium,
        fontSize = (13.5f * scale).sp,
        lineHeight = (18f * scale).sp,
        letterSpacing = (1.0f).sp,
        fontFeatureSettings = "tnum"
    )
    val body = TextStyle(
        fontFamily = mono,
        fontWeight = FontWeight.Normal,
        fontSize = (13f * scale).sp,
        lineHeight = (20f * scale).sp,
        fontFeatureSettings = "tnum"
    )
    val bodyCompact = TextStyle(
        fontFamily = mono,
        fontWeight = FontWeight.Normal,
        fontSize = (11.5f * scale).sp,
        lineHeight = (16f * scale).sp,
        fontFeatureSettings = "tnum"
    )
    val microLabel = TextStyle(
        fontFamily = mono,
        fontWeight = FontWeight.Normal,
        fontSize = (10f * scale).sp,
        lineHeight = (12.5f * scale).sp,
        letterSpacing = (1.4f).sp,
        fontFeatureSettings = "tnum"
    )
    val nativeTitle = TextStyle(
        fontFamily = DotGothicFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = (13f * scale).sp,
        lineHeight = (18f * scale).sp
    )
    val m3 = Typography(
        displayLarge = display,
        displayMedium = displayMedium,
        headlineSmall = h1,
        titleMedium = h2,
        bodyMedium = body,
        bodySmall = bodyCompact,
        labelSmall = microLabel
    )
    return TuiTypography(
        display = display,
        displayMedium = displayMedium,
        h1 = h1,
        h2 = h2,
        body = body,
        bodyCompact = bodyCompact,
        microLabel = microLabel,
        nativeTitle = nativeTitle,
        materialTypography = m3
    )
}
