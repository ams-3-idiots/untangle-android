package com.untangle.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * The shared input bar — a `[leading?] [pill field] [send]` row that composes
 * core:designsystem atoms ([UntangleTextField] + two [UntangleIconButton]s) so 2+
 * features can share one input bar with identical send behaviour.
 *
 * **Two draft-ownership modes:**
 * - **Uncontrolled (default)** — [value]/[onValueChange] both null. The bar owns its
 *   ephemeral draft (`rememberSaveable`, survives process death); on submit it fires
 *   [onSend] with the trimmed text and then **clears the field itself**. Blank input is
 *   ignored. This is the original behaviour — existing call sites are unchanged.
 * - **Controlled** — [value] and [onValueChange] both non-null. The field text is [value]
 *   and every edit is hoisted through [onValueChange]; the internal `rememberSaveable`
 *   draft is not used. On submit, [onSend] fires only when `value.trim()` is non-blank,
 *   and the bar does **not** clear — **clearing is the caller's responsibility** (the
 *   caller owns the state, e.g. to read the live draft before deciding what to do with
 *   it, then reset `value` when done).
 *
 * Passing only one of [value]/[onValueChange] is an illegal combination (controlled needs
 * both) and fails a `require` at composition time — no silent half-controlled fallback.
 *
 * Surface-agnostic on purpose: the mockups wrap this row in different strips (white bar
 * with a top shadow, a translucent blurred bar with a top hairline, or a sunk rounded
 * container). That wrapping surface is a call-site concern — pass it through [modifier]
 * (background / border / padding); this composable renders only the inner row.
 *
 * The leading option button is shown only when [onLeadingClick] is non-null (a feature
 * has wired it); otherwise it is omitted entirely. The send button is always the
 * `Solid` primary circle.
 *
 * Re-promotion note: this was a designsystem atom (`UntangleInputBar`) demoted to a
 * screen-private `ChatInputBar` in TEA-293 (single consumer). The final design confirms a
 * second consumer (the todo 할 일 입력 sheet), so it is re-promoted to core:ui [TEA-326].
 * chat's `ChatInputBar` still exists as a temporary duplicate — it is slated to be
 * replaced by this component when the chat UI is re-implemented (UI3).
 *
 * @param onSend invoked with the trimmed, non-blank draft when the user submits.
 * @param value controlled field text; when non-null (together with [onValueChange]) the
 * bar is controlled and does not own the draft. Null (default) = uncontrolled.
 * @param onValueChange controlled edit callback; required (and only allowed) when [value]
 * is non-null. Null (default) = uncontrolled.
 * @param placeholder hint shown while the field is empty.
 * @param leadingIcon glyph for the optional leading option button (defaults to a plus).
 * @param onLeadingClick action for the leading option button; when null the button is
 * not shown at all.
 * @param enabled when false, the field and buttons are inert.
 */
@Composable
fun UntangleInputBar(
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    onValueChange: ((String) -> Unit)? = null,
    placeholder: String = "",
    leadingIcon: ImageVector = Icons.Filled.Add,
    onLeadingClick: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    require((value == null) == (onValueChange == null)) {
        "UntangleInputBar controlled mode requires both value and onValueChange (or neither)."
    }
    val controlled = value != null

    // Always declared (composition rules forbid conditional remember); read/written only
    // in uncontrolled mode. In controlled mode the caller's [value] is the source of truth.
    var internalDraft by rememberSaveable { mutableStateOf("") }
    val fieldValue = value ?: internalDraft
    val onFieldChange: (String) -> Unit = onValueChange ?: { internalDraft = it }

    val submit: () -> Unit = {
        val trimmed = fieldValue.trim()
        if (trimmed.isNotEmpty()) {
            onSend(trimmed)
            // Uncontrolled owns the draft, so it clears; controlled leaves clearing to the caller.
            if (!controlled) internalDraft = ""
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (onLeadingClick != null) {
            UntangleIconButton(
                icon = leadingIcon,
                onClick = onLeadingClick,
                contentDescription = "추가",
                style = UntangleIconButtonStyle.Neutral,
                size = UntangleTheme.dimens.sendButton,
                enabled = enabled,
            )
        }

        UntangleTextField(
            value = fieldValue,
            onValueChange = onFieldChange,
            modifier = Modifier.weight(1f),
            placeholder = placeholder,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
            enabled = enabled,
        )

        UntangleIconButton(
            icon = Icons.AutoMirrored.Filled.Send,
            onClick = submit,
            contentDescription = "보내기",
            style = UntangleIconButtonStyle.Solid,
            size = UntangleTheme.dimens.sendButton,
            enabled = enabled,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleInputBarPreview() {
    UntangleTheme {
        UntangleInputBar(
            onSend = {},
            placeholder = "할 일을 빠르게 적어보세요",
            onLeadingClick = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleInputBarNoLeadingPreview() {
    UntangleTheme {
        UntangleInputBar(
            onSend = {},
            placeholder = "메시지 입력",
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleInputBarControlledPreview() {
    UntangleTheme {
        var draft by rememberSaveable { mutableStateOf("할 일을 정리하는 중") }
        UntangleInputBar(
            onSend = { draft = "" },
            value = draft,
            onValueChange = { draft = it },
            placeholder = "할 일을 빠르게 적어보세요",
            onLeadingClick = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
