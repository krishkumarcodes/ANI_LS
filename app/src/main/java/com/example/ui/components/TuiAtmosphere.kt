package com.example.ui.components

import android.provider.Settings
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.TuiTheme
import kotlin.random.Random

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

@Composable
fun TuiCanvasScaffoldBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = TuiTheme.colors
    val settings = TuiTheme.settings
    val dataSaverActive = TuiTheme.isDataSaverActive
    val reducedMotion = rememberReducedMotion()
    val renderGrain = settings.grainEnabled && !dataSaverActive && !reducedMotion

    val noisePoints = remember(renderGrain) {
        if (!renderGrain) emptyList()
        else {
            val rng = Random(1337)
            List(1100) {
                Triple(rng.nextFloat(), rng.nextFloat(), rng.nextFloat())
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bg)
    ) {
        // 24dp graph-paper grid tuned per palette
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 24.dp.toPx()
            var x = 0f
            while (x <= size.width) {
                drawLine(
                    color = colors.gridLine,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 1f
                )
                x += step
            }
            var y = 0f
            while (y <= size.height) {
                drawLine(
                    color = colors.gridLine,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
                y += step
            }
        }

        content()

        // Optional subtle film grain overlay using palette's tuned grainAlpha
        if (renderGrain && noisePoints.isNotEmpty()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val alphaBase = colors.grainAlpha
                noisePoints.forEach { (nx, ny, shade) ->
                    val dotColor = if (shade > 0.5f) {
                        colors.ink.copy(alpha = alphaBase * shade)
                    } else {
                        colors.surface2.copy(alpha = alphaBase * (1f - shade))
                    }
                    drawRect(
                        color = dotColor,
                        topLeft = Offset(nx * size.width, ny * size.height),
                        size = Size(2f, 2f)
                    )
                }
            }
        }

        // Optional subtle scanlines overlay
        if (settings.scanlinesEnabled && !reducedMotion) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val gap = 4.dp.toPx()
                val lineColor = colors.ink.copy(alpha = 0.04f)
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = lineColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                    y += gap
                }
            }
        }
    }
}

@Composable
fun TuiDottedDivider(
    modifier: Modifier = Modifier,
    color: Color = TuiTheme.colors.line
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
    ) {
        drawLine(
            color = color,
            start = Offset(0f, 0.5f),
            end = Offset(size.width, 0.5f),
            strokeWidth = 1.5f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 7f), 0f)
        )
    }
}

fun Modifier.tuiCornerBrackets(
    color: Color,
    armLength: Dp = 8.dp,
    strokeWidth: Dp = 1.5.dp
): Modifier = drawBehind {
    val arm = armLength.toPx()
    val stroke = strokeWidth.toPx()
    val w = size.width
    val h = size.height
    drawLine(color, Offset(0f, 0f), Offset(arm, 0f), stroke)
    drawLine(color, Offset(0f, 0f), Offset(0f, arm), stroke)
    drawLine(color, Offset(w - arm, 0f), Offset(w, 0f), stroke)
    drawLine(color, Offset(w, 0f), Offset(w, arm), stroke)
    drawLine(color, Offset(0f, h), Offset(arm, h), stroke)
    drawLine(color, Offset(0f, h - arm), Offset(0f, h), stroke)
    drawLine(color, Offset(w - arm, h), Offset(w, h), stroke)
    drawLine(color, Offset(w, h - arm), Offset(w, h), stroke)
}

@Composable
fun AniLsLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    blinkCursor: Boolean = true,
    lightTile: Boolean? = null
) {
    val colors = TuiTheme.colors
    val reducedMotion = rememberReducedMotion()
    val useLight = lightTile ?: !colors.isDark
    val tileBg = if (useLight) Color(0xFFD8D3C4) else Color(0xFF0E0E0C)
    val triangleColor = if (useLight) Color(0xFF1A1A17) else Color(0xFFE7E4DA)
    val cursorColor = Color(0xFFD2461C)
    val borderColor = triangleColor.copy(alpha = 0.2f)

    val cursorAlpha = if (blinkCursor && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "cursor")
        val a by transition.animateFloat(
            initialValue = 1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = 1000
                    1f at 0
                    1f at 499
                    0f at 500
                    0f at 999
                },
                repeatMode = RepeatMode.Restart
            ),
            label = "cursor_blink"
        )
        a
    } else 1f

    Canvas(modifier = modifier.size(size)) {
        val u = this.size.width / 128f
        drawRoundRect(
            color = tileBg,
            size = this.size,
            cornerRadius = CornerRadius(28f * u, 28f * u)
        )
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(u * 2f, u * 2f),
            size = Size(this.size.width - u * 4f, this.size.height - u * 4f),
            cornerRadius = CornerRadius(26f * u, 26f * u),
            style = Stroke(width = u * 2f)
        )
        val rows = listOf(
            28f to 16f,
            36f to 32f,
            44f to 48f,
            52f to 64f,
            60f to 48f,
            68f to 32f,
            76f to 16f
        )
        rows.forEach { (y, w) ->
            drawRect(
                color = triangleColor,
                topLeft = Offset(32f * u, y * u),
                size = Size(w * u, 8f * u)
            )
        }
        drawRect(
            color = cursorColor.copy(alpha = cursorAlpha),
            topLeft = Offset(32f * u, 96f * u),
            size = Size(32f * u, 8f * u)
        )
    }
}
