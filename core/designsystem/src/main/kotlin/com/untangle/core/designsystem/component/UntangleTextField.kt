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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * The generic text field atom (Figma [Component] Text Field — TF/Aichat `127:6705` ·
 * TF/Memo `189:12834` · TF/Taskplus `196:18339`, #97). [BasicTextField] with the common
 * TF text treatment: `body2` type, `label.assistive` placeholder, `primary.normal` cursor,
 * `label.normal` input text (unless [textStyle] carries its own colour — TF/Memo·Taskplus
 * render *resting* filled values in `label.neutral` at the composition level).
 * Container styling ([shape]/[backgroundColor]) is per-composition: the three TF variants
 * disagree (Aichat white pill + primary.light border · Memo gray `md` box · Taskplus
 * underline) so the composed fields in core:ui (#98) own their surfaces; the atom keeps
 * its legacy pill/darkgray defaults for existing consumers (reported, #97).
 *
 * Fully hoisted — this atom owns NO draft state; [value]/[onValueChange] belong to
 * the caller (e.g. a screen-private input bar holding its draft in `rememberSaveable`).
 *
 * [focusRequester]는 호출부가 포커스를 프로그래매틱하게 요청할 때 쓰는 옵션 seam(#138 추가 시트
 * 자동 키보드) — 기본 `null`이라 기존 호출부 동작은 그대로다.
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
    focusRequester: FocusRequester? = null,
) {
    val colors = UntangleTheme.colors
    val resolvedStyle = if (textStyle.color.isUnspecified) textStyle.copy(color = colors.label.normal) else textStyle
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
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.label.assistive,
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
