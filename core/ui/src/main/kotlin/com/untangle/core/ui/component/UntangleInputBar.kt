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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R

/**
 * The shared input bar — a `[leading?] [ pill: field + inset send ]` row composing
 * core:designsystem atoms so 2+ features share one input bar.
 *
 * **Two draft-ownership modes:**
 * - **Uncontrolled (default)** — [value]/[onValueChange] both null. The bar owns its
 *   draft (`rememberSaveable`); on submit it fires [onSend] with the trimmed text and
 *   **clears the field itself**. Blank input is ignored.
 * - **Controlled** — both non-null. Every edit is hoisted; on submit [onSend] fires
 *   only when `value.trim()` is non-blank, and the bar does **not** clear —
 *   **clearing is the caller's responsibility** (the caller owns the state).
 *
 * Passing only one of [value]/[onValueChange] is illegal (controlled needs both) and
 * fails a `require` at composition time — no silent half-controlled fallback.
 *
 * Surface: field + send live inside **one pill** (Figma TF/Aichat `196:20892`); the
 * *outer* strip wrapping the row stays a call-site concern ([modifier]). The leading
 * button is shown only when [onLeadingClick] is non-null. The inset send mirrors the
 * TF/Aichat states: muted while blank, `Solid` primary once the field has text.
 *
 * @param onSend invoked with the trimmed, non-blank draft when the user submits.
 * @param leadingIcon glyph for the leading button; `null` (default) resolves to
 * `UntangleIcons.Plus` (a `@Composable` getter, so it can't be a default value).
 * @param focusRequester optional seam letting the **caller** focus the field
 * programmatically. The bar deliberately owns no auto-focus policy — 첫 프레임에
 * 포커스하면 시트 진입 애니메이션과 키보드가 겹쳐 시트→키보드→시트로 보이므로,
 * 시트 안착을 아는 호출부가 요청 시점을 정한다.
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
    focusRequester: FocusRequester? = null,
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
            // UntangleIcons.Plus is a @Composable getter → resolve here, not as a default arg.
            val leading = leadingIcon ?: UntangleIcons.Plus
            UntangleIconButton(
                icon = leading,
                onClick = onLeadingClick,
                contentDescription = stringResource(R.string.ui_input_bar_cd_add),
                style = UntangleIconButtonStyle.Neutral,
                size = UntangleTheme.dimens.sendButton,
                enabled = enabled,
            )
        }

        // Single TF/Aichat pill: no start padding — the field's own horizontal inset
        // provides the left text gap; only a small trailing gap before the send.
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

            // Sized 40dp here (smaller than the 48 dimens.sendButton token) so it sits
            // comfortably inside the pill without changing the shared token.
            UntangleIconButton(
                icon = UntangleIcons.Send,
                onClick = submit,
                contentDescription = stringResource(R.string.ui_input_bar_cd_send),
                style = UntangleIconButtonStyle.Solid,
                size = 40.dp,
                enabled = enabled && fieldValue.isNotBlank(),
            )
        }
    }
}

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
