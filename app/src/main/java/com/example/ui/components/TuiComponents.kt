package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.TuiTheme
import kotlinx.coroutines.delay

enum class TuiBtnVariant {
    SOLID, OUTLINE, GHOST, ACCENT
}

@Composable
fun TuiPanel(
    title: String,
    modifier: Modifier = Modifier,
    collapsible: Boolean = false,
    initiallyExpanded: Boolean = true,
    trailingHeader: (@Composable () -> Unit)? = null,
    heroBrackets: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    var expanded by remember { mutableStateOf(initiallyExpanded) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .let { if (heroBrackets) it.tuiCornerBrackets(colors.ink) else it }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface2.copy(alpha = 0.55f))
                .then(
                    if (collapsible) {
                        Modifier.clickable { expanded = !expanded }
                    } else Modifier
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (collapsible) {
                    Text(
                        text = if (expanded) "▾ " else "▸ ",
                        style = type.microLabel,
                        color = colors.accent
                    )
                }
                Text(
                    text = title.uppercase(),
                    style = type.microLabel,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            trailingHeader?.invoke()
        }

        TuiDottedDivider()

        AnimatedVisibility(
            visible = !collapsible || expanded,
            enter = androidx.compose.animation.expandVertically(tween(140)),
            exit = androidx.compose.animation.shrinkVertically(tween(120))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                content = content
            )
        }
    }
}

@Composable
fun TuiKVTable(
    rows: List<Pair<String, String>>,
    modifier: Modifier = Modifier
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        rows.forEach { (k, v) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = k.uppercase(),
                    style = type.microLabel,
                    color = colors.inkDim,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                ) {
                    TuiDottedDivider(color = colors.line.copy(alpha = 0.6f))
                }
                Text(
                    text = v.ifBlank { "—" },
                    style = type.bodyCompact,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun TuiSegBar(
    value: Float,
    max: Float,
    modifier: Modifier = Modifier,
    segments: Int = 20,
    segmentHeight: Dp = 12.dp,
    highlightCurrent: Boolean = true,
    onSelectSegment: ((Int) -> Unit)? = null
) {
    val colors = TuiTheme.colors
    val clamped = if (max <= 0f) 0f else (value / max).coerceIn(0f, 1f)
    val filledCount = kotlin.math.round(clamped * segments).toInt().coerceIn(0, segments)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until segments) {
            val isFilled = i < filledCount
            val isCurrentEdge = highlightCurrent && filledCount > 0 && i == filledCount - 1
            val segColor = when {
                isCurrentEdge -> colors.accent
                isFilled -> colors.ink
                else -> colors.line.copy(alpha = 0.35f)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(segmentHeight)
                    .background(segColor, RoundedCornerShape(1.dp))
                    .then(
                        if (onSelectSegment != null) {
                            Modifier.clickable { onSelectSegment(i + 1) }
                        } else Modifier
                    )
            )
        }
    }
}

@Composable
fun TuiBtn(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: TuiBtnVariant = TuiBtnVariant.OUTLINE,
    enabled: Boolean = true,
    loading: Boolean = false,
    bracketed: Boolean = true,
    contentDescription: String? = null
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val hapticsEnabled = TuiTheme.settings.hapticsEnabled
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val baseBg = when (variant) {
        TuiBtnVariant.SOLID -> colors.ink
        TuiBtnVariant.ACCENT -> colors.accent
        TuiBtnVariant.OUTLINE -> colors.surface
        TuiBtnVariant.GHOST -> Color.Transparent
    }
    val baseFg = when (variant) {
        TuiBtnVariant.SOLID -> colors.bg
        TuiBtnVariant.ACCENT -> colors.onAccent
        TuiBtnVariant.OUTLINE -> colors.ink
        TuiBtnVariant.GHOST -> colors.ink
    }
    // Instant invert when pressed
    val bg = if (pressed && enabled && !loading) baseFg else baseBg
    val fg = if (pressed && enabled && !loading) baseBg else baseFg
    val borderColor = when {
        !enabled -> colors.line.copy(alpha = 0.45f)
        variant == TuiBtnVariant.GHOST -> Color.Transparent
        variant == TuiBtnVariant.ACCENT -> colors.accent
        else -> colors.ink
    }

    val spinnerChars = listOf("▖", "▘", "▝", "▗")
    var spinIdx by remember { mutableStateOf(0) }
    LaunchedEffect(loading) {
        while (loading) {
            delay(140)
            spinIdx = (spinIdx + 1) % spinnerChars.size
        }
    }

    val displayText = when {
        loading && bracketed -> "[ ${label.uppercase()}… ${spinnerChars[spinIdx]} ]"
        loading -> "${label.uppercase()}… ${spinnerChars[spinIdx]}"
        bracketed -> "[ ${label.uppercase()} ]"
        else -> label.uppercase()
    }

    Surface(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
            .clickable(
                enabled = enabled && !loading,
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    if (hapticsEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onClick()
                }
            ),
        color = bg,
        shape = RoundedCornerShape(2.dp),
        border = if (variant != TuiBtnVariant.GHOST) BorderStroke(1.dp, borderColor) else null
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = displayText,
                style = type.microLabel,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TuiChip(
    label: String,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val bg = if (selected) colors.ink else colors.surface
    val fg = if (selected) colors.bg else colors.ink
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 32.dp)
            .background(bg, RoundedCornerShape(2.dp))
            .border(1.dp, if (selected) colors.ink else colors.line, RoundedCornerShape(2.dp))
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            )
            .padding(horizontal = 8.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label.uppercase(),
            style = type.microLabel,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun TuiTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showKeyHints: Boolean = true
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
    ) {
        tabs.forEachIndexed { index, title ->
            val active = index == selectedIndex
            Column(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 44.dp)
                    .clickable { onSelect(index) }
                    .padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    if (showKeyHints) {
                        Text(
                            text = "^${index + 1} ",
                            style = type.microLabel,
                            color = if (active) colors.accent else colors.inkDim.copy(alpha = 0.65f)
                        )
                    }
                    Text(
                        text = title.uppercase(),
                        style = type.microLabel,
                        color = if (active) colors.ink else colors.inkDim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(if (active) colors.accent else Color.Transparent)
                )
            }
        }
    }
}

@Composable
fun TuiStepper(
    current: Int,
    total: Int?,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val totalStr = total?.toString()?.padStart(2, '0') ?: "??"
    val curStr = current.toString().padStart(2, '0')

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TuiBtn(
            label = "−",
            onClick = onDecrement,
            enabled = current > 0,
            variant = TuiBtnVariant.OUTLINE,
            contentDescription = "Decrease episode"
        )
        Box(
            modifier = Modifier
                .background(colors.surface2, RoundedCornerShape(2.dp))
                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$curStr / $totalStr",
                style = type.h2,
                color = colors.ink
            )
        }
        TuiBtn(
            label = "+",
            onClick = onIncrement,
            enabled = total == null || current < total,
            variant = TuiBtnVariant.SOLID,
            contentDescription = "Increase episode"
        )
    }
}

@Composable
fun TuiAsciiEmpty(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "┌──────────────┐\n│  [ NO DATA ] │\n│   ░░░░░░░░   │\n└──────────────┘",
            style = type.bodyCompact,
            color = colors.inkDim
        )
        Text(
            text = title.uppercase(),
            style = type.h2,
            color = colors.ink
        )
        Text(
            text = subtitle,
            style = type.bodyCompact,
            color = colors.inkDim
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            TuiBtn(
                label = actionLabel,
                onClick = onAction,
                variant = TuiBtnVariant.ACCENT
            )
        }
    }
}

@Composable
fun TuiErrorBanner(
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(2.dp))
            .border(1.dp, colors.err, RoundedCornerShape(2.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = message.uppercase(),
            style = type.microLabel,
            color = colors.err,
            modifier = Modifier.weight(1f)
        )
        if (onRetry != null) {
            Spacer(Modifier.width(8.dp))
            TuiBtn(
                label = "RETRY NOW",
                onClick = onRetry,
                variant = TuiBtnVariant.OUTLINE
            )
        }
    }
}

@Composable
fun TuiSafeErrorCard(
    panelTitle: String,
    message: String = "PANEL FAILED",
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(2.dp))
            .border(1.dp, colors.err, RoundedCornerShape(2.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "ERR // ${panelTitle.uppercase()} // ${message.uppercase()}",
            style = type.microLabel,
            color = colors.err
        )
        if (onRetry != null) {
            TuiBtn(
                label = "RETRY",
                onClick = onRetry,
                variant = TuiBtnVariant.OUTLINE
            )
        }
    }
}

@Composable
fun TuiToastBanner(
    message: String?,
    undoLabel: String? = null,
    onUndo: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    AnimatedVisibility(
        visible = message != null,
        enter = androidx.compose.animation.fadeIn(tween(120)),
        exit = androidx.compose.animation.fadeOut(tween(120)),
        modifier = modifier
    ) {
        if (message != null) {
            LaunchedEffect(message) {
                delay(2400)
                onDismiss()
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.ink, RoundedCornerShape(2.dp))
                    .border(1.dp, colors.accent, RoundedCornerShape(2.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "> $message",
                    style = type.microLabel,
                    color = colors.bg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (undoLabel != null && onUndo != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "[ $undoLabel ]",
                        style = type.microLabel,
                        color = colors.accent,
                        modifier = Modifier
                            .clickable {
                                onUndo()
                                onDismiss()
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TuiBlockSpinner(
    modifier: Modifier = Modifier,
    color: Color = TuiTheme.colors.inkDim
) {
    val type = TuiTheme.type
    val frames = listOf("▖", "▘", "▝", "▗")
    val transition = rememberInfiniteTransition(label = "spinner")
    val idx by transition.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 520
                0f at 0
                1f at 130
                2f at 260
                3f at 390
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "spinner_idx"
    )
    Text(
        text = frames[idx.toInt().coerceIn(0, 3)],
        style = type.h2,
        color = color,
        modifier = modifier
    )
}

@Composable
fun TuiSkeletonBlock(
    modifier: Modifier = Modifier,
    height: Dp = 80.dp
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val transition = rememberInfiniteTransition(label = "skel")
    val phase by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 800
                0.35f at 0
                0.65f at 400
                0.35f at 799
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "skel_alpha"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(colors.surface2.copy(alpha = phase), RoundedCornerShape(2.dp))
            .border(1.dp, colors.line.copy(alpha = 0.4f), RoundedCornerShape(2.dp))
            .padding(8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = "░░░░░░░░░░░░░░░░",
            style = type.microLabel,
            color = colors.inkDim.copy(alpha = 0.45f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TuiBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.ink,
        shape = RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp),
        dragHandle = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface2)
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "═══════════",
                    style = type.microLabel,
                    color = colors.inkDim
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "// ${title.uppercase()}",
                    style = type.h2,
                    color = colors.ink
                )
                Text(
                    text = "[ CLOSE ]",
                    style = type.microLabel,
                    color = colors.inkDim,
                    modifier = Modifier
                        .clickable(onClick = onDismiss)
                        .padding(4.dp)
                )
            }
            TuiDottedDivider()
            content()
        }
    }
}
