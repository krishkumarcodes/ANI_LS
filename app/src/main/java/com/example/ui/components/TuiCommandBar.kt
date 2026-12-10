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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.ui.theme.TuiTheme

private val COMMAND_SUGGESTIONS = listOf(
    "search " to "search <text>",
    "src anilist" to "src al|mal|kt",
    "src jikan" to "src jikan",
    "src kitsu" to "src kitsu",
    "theme paper" to "theme paper",
    "theme ink" to "theme ink",
    "theme blueprint" to "theme blueprint",
    "font jetbrains" to "font <name>",
    "list watching" to "list watching",
    "list completed" to "list completed",
    "list plan" to "list plan",
    "random" to "random",
    "export" to "export",
    "import" to "import",
    "help" to "help"
)

@Composable
fun TuiCommandBar(
    visible: Boolean,
    onExecute: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TuiTheme.colors
    val type = TuiTheme.type
    var input by remember { mutableStateOf("") }

    val matching = remember(input) {
        val q = input.trim().lowercase()
        if (q.isEmpty()) COMMAND_SUGGESTIONS.take(7)
        else COMMAND_SUGGESTIONS.filter {
            it.first.startsWith(q) || it.second.contains(q)
        }.take(6)
    }

    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(tween(120)),
        exit = shrinkVertically(tween(100)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .border(1.dp, colors.ink)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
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
                    color = colors.accent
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
                        if (input.isEmpty()) {
                            Text(
                                text = "type a command (help, search, src, theme, random)…",
                                style = type.bodyCompact,
                                color = colors.inkDim
                            )
                        }
                        inner()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_bar_input")
                )
                if (input.isNotBlank()) {
                    Text(
                        text = "[ RUN ]",
                        style = type.microLabel,
                        color = colors.accent,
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
