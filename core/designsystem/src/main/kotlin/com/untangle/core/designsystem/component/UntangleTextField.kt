package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * The generic pill text field (TEA-293 atom restructure — generalises the field part
 * of the old `UntangleInputBar`). [BasicTextField] on a tinted pill surface:
 * `label.neutral` placeholder, `primary.normal` cursor, `label.strong` text (unless [textStyle] carries its
 * own colour), horizontal padding 20 / vertical 12.
 *
 * Fully hoisted — this atom owns NO draft state; [value]/[onValueChange] belong to
 * the caller (e.g. a screen-private input bar holding its draft in `rememberSaveable`).
 */
@Composable
fun UntangleTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    textStyle: TextStyle = UntangleTheme.typography.body2,
    shape: Shape = UntangleTheme.shapes.pill,
    backgroundColor: Color = UntangleTheme.colors.background.darkgray,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = true,
    enabled: Boolean = true,
) {
    val colors = UntangleTheme.colors
    val resolvedStyle = if (textStyle.color.isUnspecified) textStyle.copy(color = colors.label.strong) else textStyle
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .padding(horizontal = UntangleTheme.dimens.space5, vertical = UntangleTheme.dimens.space3),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = resolvedStyle,
            cursorBrush = SolidColor(colors.primary.normal),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.label.neutral,
                        style = textStyle,
                    )
                }
                inner()
            },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleTextFieldPreview() {
    UntangleTheme {
        UntangleTextField(
            value = "",
            onValueChange = {},
            placeholder = "메시지를 입력하세요",
            modifier = Modifier.padding(8.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleTextFieldFilledPreview() {
    UntangleTheme {
        UntangleTextField(
            value = "보고서 초안 마무리하기",
            onValueChange = {},
            modifier = Modifier.padding(8.dp),
        )
    }
}
