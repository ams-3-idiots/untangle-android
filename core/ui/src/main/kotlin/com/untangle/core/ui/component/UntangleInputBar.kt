package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * The shared input bar — a `[leading?] [ pill: field + inset send ]` row that composes
 * core:designsystem atoms ([UntangleTextField] + [UntangleIconButton]s) so 2+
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
 * Surface: the field and the send button live inside **one pill** (Figma TF/Aichat `196:20892`).
 * That pill — a nested `Row` — owns the whole surface: the white fill (`background.basic`),
 * the `primary.light` (violet/300) hairline, and the rounded corners (`shapes.pill`). The
 * [UntangleTextField] inside is **transparent and border-less** (it no longer carries its own
 * pill); its built-in horizontal padding supplies the left text inset, so the pill adds no
 * start padding — only a small trailing gap before the inset send. The *outer* strip that
 * wraps the whole row (white bar with a top shadow, a translucent blurred bar, a sunk rounded
 * container) stays a call-site concern — pass it through [modifier].
 *
 * The leading option button is the one element that stays **outside** the pill (to its left)
 * and is shown only when [onLeadingClick] is non-null (a feature has wired it); otherwise it is
 * omitted entirely. The **inset** send button mirrors the TF/Aichat send states: the `Solid`
 * primary circle once the field has text (Typing/Filled) and the muted disabled look
 * (`label.disable` fill + white glyph) while it is blank (Default/Placeholder) — a blank
 * submit would no-op anyway.
 *
 * History: this was a designsystem atom demoted to a screen-private `ChatInputBar` in
 * TEA-293 (single consumer), then re-promoted to core:ui when a second consumer was
 * confirmed (the todo 할 일 입력 sheet) [TEA-326]. As of the Chat UI re-implementation
 * [TEA-296] both consumers use this component — the chat `ChatInputBar` duplicate is gone.
 *
 * @param onSend invoked with the trimmed, non-blank draft when the user submits.
 * @param value controlled field text; when non-null (together with [onValueChange]) the
 * bar is controlled and does not own the draft. Null (default) = uncontrolled.
 * @param onValueChange controlled edit callback; required (and only allowed) when [value]
 * is non-null. Null (default) = uncontrolled.
 * @param placeholder hint shown while the field is empty.
 * @param leadingIcon glyph for the optional leading option button; `null` (default) resolves
 * to the custom `UntangleIcons.Plus` (a `@Composable` getter, so it can't be a default value).
 * @param onLeadingClick action for the leading option button; when null the button is
 * not shown at all.
 * @param enabled when false, the field and buttons are inert.
 * @param autoFocus when true, the bar focuses its field once on first composition so the
 * keyboard comes up by itself (#138 — 시트가 열리자마자 바로 타이핑해야 하는 호출부, 예:
 * 할 일 추가 바텀시트). Default false, so long-lived bars (chat) are untouched.
 */
@Composable
fun UntangleInputBar(
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    onValueChange: ((String) -> Unit)? = null,
    placeholder: String = "",
    leadingIcon: ImageVector? = null,
    onLeadingClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    autoFocus: Boolean = false,
) {
    require((value == null) == (onValueChange == null)) {
        "UntangleInputBar controlled mode requires both value and onValueChange (or neither)."
    }
    val controlled = value != null

    val focusRequester = remember { FocusRequester() }
    if (autoFocus) {
        LaunchedEffect(Unit) {
            // ModalBottomSheet 진입 애니메이션과의 경합 회피(한 프레임 양보) — 첫 프레임에
            // 바로 requestFocus 하면 시트가 아직 자리를 잡는 중이라 포커스가 유실될 수 있다.
            withFrameNanos {}
            focusRequester.requestFocus()
        }
    }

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
            // UntangleIcons.Plus is a @Composable getter → resolve here, not as a default arg.
            val leading = leadingIcon ?: UntangleIcons.Plus
            UntangleIconButton(
                icon = leading,
                onClick = onLeadingClick,
                contentDescription = "추가",
                style = UntangleIconButtonStyle.Neutral,
                size = UntangleTheme.dimens.sendButton,
                enabled = enabled,
            )
        }

        // Single TF/Aichat pill (Figma 196:20892): the pill container owns the white fill,
        // the primary.light (violet/300) hairline and the rounded corners; the field + the
        // inset send sit inside it. No start padding — the field's own space5 (20) horizontal
        // inset provides the left text gap; only a small trailing gap before the send.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .height(56.dp)
                .clip(UntangleTheme.shapes.pill)
                .background(UntangleTheme.colors.background.basic)
                .border(
                    width = UntangleTheme.dimens.hairline,
                    color = UntangleTheme.colors.primary.light,
                    shape = UntangleTheme.shapes.pill,
                )
                .padding(end = 8.dp),
        ) {
            // Transparent, border-less field — the pill above owns the surface.
            UntangleTextField(
                value = fieldValue,
                onValueChange = onFieldChange,
                modifier = Modifier.weight(1f),
                placeholder = placeholder,
                backgroundColor = Color.Transparent,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                enabled = enabled,
                focusRequester = focusRequester,
            )

            // Inset send mirrors the TF/Aichat states: muted (label.disable) when blank like
            // Default/Placeholder, active primary.normal once there's text like Typing/Filled.
            // Sized 40dp at the call site (smaller than the 48 dimens.sendButton token) so it
            // sits comfortably inside the pill without changing the shared token.
            UntangleIconButton(
                icon = UntangleIcons.Send,
                onClick = submit,
                contentDescription = "보내기",
                style = UntangleIconButtonStyle.Solid,
                size = 40.dp,
                enabled = enabled && fieldValue.isNotBlank(),
            )
        }
    }
}

// Empty field → muted (disabled-look) send, like TF/Aichat Default/Placeholder.
@Preview(showBackground = true)
@Composable
private fun UntangleInputBarEmptyPreview() {
    UntangleTheme {
        UntangleInputBar(
            onSend = {},
            placeholder = "할 일을 빠르게 적어보세요",
            onLeadingClick = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

// Field with text → active primary send, like TF/Aichat Typing/Filled.
@Preview(showBackground = true)
@Composable
private fun UntangleInputBarTypingPreview() {
    UntangleTheme {
        UntangleInputBar(
            onSend = {},
            value = "병원 예약하기",
            onValueChange = {},
            placeholder = "해야 할 일이 무엇인가요?",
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
