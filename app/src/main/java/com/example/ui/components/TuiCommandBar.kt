package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.TuiTheme

private val COMMAND_SUGGESTIONS = listOf(
    "search " to "search <text>",
    "src anilist" to "src anilist",
    "src jikan" to "src jikan",
    "src kitsu" to "src kitsu",
    "theme paper" to "theme paper",
    "theme ink" to "theme ink",
    "theme blueprint" to "theme blueprint",
    "theme phosphor" to "theme phosphor",
    "theme amber" to "theme amber",
    "theme slate" to "theme slate",
    "theme sakura" to "theme sakura",
    "theme concrete" to "theme concrete",
    "theme system" to "theme system",
    "name " to "name <text>",
    "font jetbrains" to "font jetbrains",
    "list watching" to "list watching",
    "list completed" to "list completed",
    "list plan" to "list plan",
    "random" to "random",
    "export" to "export",
    "import" to "import",
    "clear" to "clear",
    "help" to "help"
)

@Composable
fun TuiCommandBar(
    visible: Boolean,
    terminalOutput: List<String> = emptyList(),
    commandHistory: List<String> = emptyList(),
    onExecute: (String) -> Unit,
    onClearOutput: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    var input by remember { mutableStateOf("") }
    val outputScroll = rememberScrollState()

    LaunchedEffect(terminalOutput.size) {
        if (terminalOutput.isNotEmpty()) {
            outputScroll.animateScrollTo(outputScroll.maxValue)
        }
    }

    val matching = remember(input) {
        val q = input.trim().lowercase()
        if (q.isEmpty()) COMMAND_SUGGESTIONS.take(8)
        else COMMAND_SUGGESTIONS.filter {
            it.first.startsWith(q) || it.second.contains(q)
        }.take(8)
    }

    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(tween(120)),
        exit = shrinkVertically(tween(100)),
        modifier = modifier.imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .border(1.dp, colors.ink)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (terminalOutput.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 175.dp)
                        .background(colors.bg, RoundedCornerShape(2.dp))
                        .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "TERM // OUTPUT", style = type.microLabel, color = colors.inkDim)
                        Text(
                            text = "[ CLEAR ]",
                            style = type.microLabel,
                            color = colors.accentText,
                            modifier = Modifier
                                .clickable(onClick = onClearOutput)
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                    TuiDottedDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(outputScroll),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        terminalOutput.forEach { line ->
                            val lineColor = when {
                                line.startsWith("ERR:") -> colors.err
                                line.startsWith("OK") -> colors.ok
                                line.startsWith(">") -> colors.accentText
                                else -> colors.ink
                            }
                            Text(
                                text = line,
                                style = type.microLabel,
                                color = lineColor
                            )
                        }
                    }
                }
            }

            if (commandHistory.isNotEmpty() && input.isBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "HIST:", style = type.microLabel, color = colors.inkDim)
                    commandHistory.take(10).forEach { hist ->
                        TuiChip(
                            label = hist,
                            selected = false,
                            minHeight = 30.dp,
                            onClick = { input = hist }
                        )
                    }
                }
            }

            // Autocomplete strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                matching.forEach { (cmd, label) ->
                    TuiChip(
                        label = label,
                        selected = false,
                        minHeight = 30.dp,
                        onClick = {
                            if (cmd.endsWith(" ")) {
                                input = cmd
                            } else {
                                onExecute(cmd)
                                input = ""
                            }
                        }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bg, RoundedCornerShape(2.dp))
                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "→",
                    style = type.body,
                    color = colors.accentText
                )
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    textStyle = type.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (input.isNotBlank()) {
                                onExecute(input)
                                input = ""
                            }
                        }
                    ),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (input.isEmpty()) {
                                Text(
                                    text = "type a command…",
                                    style = type.bodyCompact,
                                    color = colors.inkDim,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_bar_input")
                )
                if (input.isNotBlank()) {
                    Text(
                        text = "[ RUN ]",
                        style = type.microLabel,
                        color = colors.accentText,
                        modifier = Modifier
                            .clickable {
                                onExecute(input)
                                input = ""
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = "[ ✕ ]",
                    style = type.microLabel,
                    color = colors.inkDim,
                    modifier = Modifier
                        .clickable(onClick = onClose)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
    }
}
