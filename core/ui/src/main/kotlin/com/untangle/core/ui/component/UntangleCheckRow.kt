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
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * The shared "toggle + title" row: a leading round [UntangleCheckbox] (Figma
 * Btn/Checkbox_r `110:658`), a weighted title, and an optional [trailing] slot.
 * Fully stateless — [checked]/[onToggle] and all text styling are hoisted.
 *
 * Deliberately domain-free: it knows nothing about "done" semantics — consumers express
 * the completed look by passing a styled [textStyle] (e.g. `label.neutral` +
 * `LineThrough`); when [textStyle] carries no colour it defaults to `label.strong`.
 * Scope: the leading-**circle**-check row only — square checks and right-aligned card
 * checks live in feature composites.
 *
 * @param onToggle invoked when the checkbox is tapped (ignored while [enabled] is false).
 */
@Composable
fun UntangleCheckRow(
    text: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    checkSize: Dp = UntangleTheme.dimens.checkCircle,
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
            modifier = Modifier.padding(16.dp),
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
            modifier = Modifier.padding(16.dp),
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
            modifier = Modifier.padding(16.dp),
        )
    }
}
