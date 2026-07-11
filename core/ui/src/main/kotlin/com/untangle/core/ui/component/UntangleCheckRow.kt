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
 * The shared "toggle + title" row: a leading round [UntangleCheckbox] (Figma Btn/Checkbox_r
 * `110:658` — `dimens.checkCircle` 28dp), a weighted title, and an optional [trailing] slot.
 * Fully stateless — [checked]/[onToggle] and all text styling are hoisted, so 2+ features
 * (the Today list rows and the task-detail title) render one consistent check row.
 *
 * Deliberately domain-free: it takes a plain [text] + [textStyle] and knows nothing about
 * "done" semantics. Consumers express the completed look themselves by passing a styled
 * [textStyle] (e.g. `subtitle2.copy(color = colors.label.neutral,
 * textDecoration = TextDecoration.LineThrough)`) — no `Todo`/`Priority` types cross this
 * boundary. When [textStyle] carries no colour it defaults to `label.strong`.
 *
 * Scope: this primitive is the leading-**circle**-check row only. The square check
 * (Btn/Checkbox_b — AI 쪼개기 확정) and the right-aligned card checks live in feature
 * composites (todo home card, chat 담기 card) — they are not this row [TEA-326 · #98].
 *
 * @param text the title shown next to the checkbox.
 * @param checked whether the checkbox is currently on.
 * @param onToggle invoked when the checkbox is tapped (ignored while [enabled] is false).
 * @param checkSize 리딩 체크박스 지름, 기본 `dimens.checkCircle`(28dp).
 * @param textStyle style for the title; `ink` colour is applied when the style has none.
 * @param enabled when false, taps on the checkbox are ignored.
 * @param trailing optional content pinned to the row's end (e.g. a small action button).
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
