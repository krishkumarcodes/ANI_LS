package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.example.data.model.PosterFxMode
import com.example.ui.theme.TuiTheme

fun parseHexColorOrNull(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    return try {
        val clean = hex.trim().removePrefix("#")
        val value = clean.toLong(16)
        when (clean.length) {
            6 -> Color(0xFF000000L or value)
            8 -> Color(value)
            else -> null
        }
    } catch (_: Exception) {
        null
    }
}

@Composable
fun TuiPosterImage(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    coverColorHex: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    showBorder: Boolean = true
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val posterFx = TuiTheme.settings.posterFx
    val placeholderBg = remember(coverColorHex, colors) {
        parseHexColorOrNull(coverColorHex) ?: colors.surface2
    }
    var state by remember(url) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }

    val colorFilter = remember(posterFx) {
        if (posterFx == PosterFxMode.MONO_DITHER) {
            val bw = ColorMatrix().apply { setToSaturation(0f) }
            val contrast = 1.35f
            val t = (-0.5f * contrast + 0.5f) * 255f
            val contrastMatrix = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, t,
                    0f, contrast, 0f, 0f, t,
                    0f, 0f, contrast, 0f, t,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            bw.timesAssign(contrastMatrix)
            ColorFilter.colorMatrix(bw)
        } else null
    }

    val initials = remember(title) {
        title.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.take(1).uppercase() }
            .ifBlank { "??" }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(2.dp))
            .background(placeholderBg)
            .then(
                if (showBorder) Modifier.border(1.dp, colors.line, RoundedCornerShape(2.dp))
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(url)
                    .crossfade(160)
                    .build(),
                contentDescription = title,
                contentScale = contentScale,
                colorFilter = colorFilter,
                onState = { state = it },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (url.isNullOrBlank() || state is AsyncImagePainter.State.Error) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.surface2)
                    .padding(6.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "[ NO IMG ]",
                    style = type.microLabel,
                    color = colors.inkDim,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = initials,
                    style = type.h1,
                    color = colors.ink,
                    textAlign = TextAlign.Center
                )
            }
        } else if (state is AsyncImagePainter.State.Loading) {
            TuiBlockSpinner(color = colors.ink)
        } else if (state is AsyncImagePainter.State.Success) {
            // Subtle halftone/dot overlay
            val dotAlpha = if (posterFx == PosterFxMode.MONO_DITHER) 0.18f else 0.08f
            val dotStep = if (posterFx == PosterFxMode.MONO_DITHER) 4.dp else 5.dp
            Canvas(modifier = Modifier.fillMaxSize()) {
                val step = dotStep.toPx()
                val dotColor = colors.ink.copy(alpha = dotAlpha)
                var y = step / 2f
                var row = 0
                while (y < size.height) {
                    var x = if (row % 2 == 0) step / 2f else step
                    while (x < size.width) {
                        drawCircle(
                            color = dotColor,
                            radius = 0.85f,
                            center = Offset(x, y)
                        )
                        x += step
                    }
                    y += step
                    row++
                }
            }
        }
    }
}
