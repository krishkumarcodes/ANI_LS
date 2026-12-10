package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.model.AnimeSource
import com.example.data.model.SourceStatus
import com.example.ui.theme.TuiTheme
import com.example.ui.viewmodel.BootState

@Composable
fun SplashBootOverlay(
    bootState: BootState,
    onSkip: () -> Unit
) {
    val type = TuiTheme.type
    val bg = Color(0xFF0C0C0B)
    val ink = Color(0xFFE7E4DA)
    val dim = Color(0xFF8A877C)
    val ok = Color(0xFF7DB58A)
    val warn = Color(0xFFE0B45A)
    val err = Color(0xFFD9695F)
    val accent = Color(0xFFD2461C)

    AnimatedVisibility(
        visible = bootState.visible,
        exit = fadeOut(tween(180))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bg)
                .clickable(onClick = onSkip)
                .safeDrawingPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .border(1.dp, ink.copy(alpha = 0.22f), RoundedCornerShape(2.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AniLsLogoMark(size = 44.dp, blinkCursor = true, lightTile = false)
                    Column {
                        Text(text = "ANI_LS", style = type.displayMedium, color = ink)
                        Text(text = "TERMINAL ANIME INDEX", style = type.microLabel, color = dim)
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(text = "> ANI_LS v${com.example.BuildConfig.VERSION_NAME} // BOOTING KERNEL", style = type.bodyCompact, color = ink)
                Text(text = "> LOADING SOURCES...", style = type.bodyCompact, color = dim)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        AnimeSource.ANILIST to "ANILIST GRAPHQL",
                        AnimeSource.JIKAN to "JIKAN / MAL REST",
                        AnimeSource.KITSU to "KITSU JSON:API"
                    ).forEach { (src, label) ->
                        val health = bootState.sourceStatus[src]
                        val status = health?.status ?: SourceStatus.CHECKING
                        val tag = when (status) {
                            SourceStatus.CHECKING -> "[....]"
                            SourceStatus.OK -> "[OK]"
                            SourceStatus.SLOW -> "[SLOW]"
                            SourceStatus.DEGRADED, SourceStatus.DOWN -> "[FAIL]"
                        }
                        val tagColor = when (status) {
                            SourceStatus.CHECKING -> dim
                            SourceStatus.OK -> ok
                            SourceStatus.SLOW -> warn
                            SourceStatus.DEGRADED, SourceStatus.DOWN -> err
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "  :: $label", style = type.microLabel, color = ink)
                            Text(text = tag, style = type.microLabel, color = tagColor)
                        }
                    }
                }

                // Segmented boot bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    for (i in 0 until 20) {
                        val filled = i < bootState.progressSegments
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(10.dp)
                                .background(
                                    when {
                                        filled && i == bootState.progressSegments - 1 -> accent
                                        filled -> ink
                                        else -> ink.copy(alpha = 0.15f)
                                    }
                                )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (bootState.ready) "> READY_" else "> PROBING ENDPOINTS_",
                        style = type.bodyCompact,
                        color = if (bootState.ready) ok else accent
                    )
                    Text(
                        text = "[ TAP TO SKIP ]",
                        style = type.microLabel,
                        color = dim
                    )
                }
            }
        }
    }
}
