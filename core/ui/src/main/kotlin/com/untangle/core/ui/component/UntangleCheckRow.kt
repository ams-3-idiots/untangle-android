package com.untangle.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxSize
import com.untangle.core.designsystem.theme.UntangleTheme

/** Figma Btn/Checkbox_r `110:658`. */
@Composable
fun UntangleCheckRow(
    text: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    checkSize: Dp = UntangleCheckboxSize.large,
    textStyle: TextStyle = UntangleTheme.typography.subtitle2,
    enabled: Boolean = true,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = UntangleTheme.colors
    val resolvedStyle = if (textStyle.color.isUnspecified) textStyle.copy(color = colors.label.strong) else textStyle

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        modifier = modifier.fillMaxWidth(),
    ) {
        UntangleCheckbox(
            checked = checked,
            onToggle = { if (enabled) onToggle() },
            size = checkSize,
        )
        Text(
            text = text,
            style = resolvedStyle,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke(this)
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleCheckRowPreview() {
    UntangleTheme {
        UntangleCheckRow(
            text = "보고서 초안 마무리하기",
            checked = false,
            onToggle = {},
            modifier = Modifier.padding(UntangleTheme.dimens.space4),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleCheckRowDonePreview() {
    UntangleTheme {
        UntangleCheckRow(
            text = "우유 사기",
            checked = true,
            onToggle = {},
            textStyle = UntangleTheme.typography.subtitle2.copy(
                color = UntangleTheme.colors.label.neutral,
                textDecoration = TextDecoration.LineThrough,
            ),
            modifier = Modifier.padding(UntangleTheme.dimens.space4),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleCheckRowTrailingPreview() {
    UntangleTheme {
        UntangleCheckRow(
            text = "PPT 초안 작성",
            checked = false,
            onToggle = {},
            trailing = {
                Text(
                    text = "25분",
                    style = UntangleTheme.typography.caption1,
                    color = UntangleTheme.colors.label.neutral,
                )
            },
            modifier = Modifier.padding(UntangleTheme.dimens.space4),
        )
    }
}
