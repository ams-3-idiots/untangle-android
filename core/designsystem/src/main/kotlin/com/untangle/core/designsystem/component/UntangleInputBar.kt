package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Chat input bar (DESIGN-SPEC(TEA-293) §5): a `paperSunk` pill text field between a
 * `paperSunk` circular leading button (attach/plus) and a 48dp `primaryDeep` circular
 * send button, on a white strip with a top hairline. Owns its ephemeral draft text;
 * [onSend] receives the trimmed text and the field clears (blank input is ignored).
 *
 * @param onLeadingClick optional action for the leading circle button; when null the
 * button is shown disabled (visual parity with the mockup until a feature wires it).
 */
@Composable
fun UntangleInputBar(
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    onLeadingClick: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val colors = UntangleTheme.colors
    val submit: () -> Unit = {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) {
            onSend(trimmed)
            text = ""
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(colors.white)
            .drawBehind {
                drawLine(
                    color = colors.border,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
    ) {
        UntangleCircleIconButton(
            icon = Icons.Filled.Add,
            onClick = onLeadingClick ?: {},
            contentDescription = "추가",
            size = UntangleTheme.dimens.sendButton,
            enabled = enabled && onLeadingClick != null,
        )

        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                .clip(UntangleTheme.shapes.pill)
                .background(colors.paperSunk)
                .padding(horizontal = 18.dp, vertical = 13.dp),
        ) {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                enabled = enabled,
                singleLine = true,
                textStyle = UntangleTheme.typography.bodyMedium.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (text.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = colors.inkSoft,
                            style = UntangleTheme.typography.bodyMedium,
                        )
                    }
                    inner()
                },
            )
        }

        UntangleCircleIconButton(
            icon = Icons.AutoMirrored.Filled.Send,
            onClick = submit,
            contentDescription = "보내기",
            style = UntangleCircleIconButtonStyle.Primary,
            size = UntangleTheme.dimens.sendButton,
            enabled = enabled,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleInputBarPreview() {
    UntangleTheme {
        UntangleInputBar(onSend = {}, placeholder = "메시지를 입력하세요")
    }
}
