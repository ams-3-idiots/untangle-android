package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Figma [Component] Text Field — TF/Aichat `127:6705` · TF/Memo `189:12834` ·
 * TF/Taskplus `196:18339`. 세 변형이 컨테이너 스펙을 공유하지 않아 [shape]/[backgroundColor]는
 * 조합 측(core:ui) 소관이고 아톰은 텍스트 처리만 정본으로 갖는다.
 */
@Composable
fun UntangleTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    textStyle: TextStyle = UntangleTheme.typography.body2,
    placeholderStyle: TextStyle? = null,
    cursorColor: Color = UntangleTheme.colors.primary.normal,
    shape: Shape = UntangleTheme.shapes.pill,
    backgroundColor: Color = UntangleTheme.colors.background.darkgray,
    contentPadding: PaddingValues = PaddingValues(
        horizontal = UntangleTheme.dimens.space5,
        vertical = UntangleTheme.dimens.space3,
    ),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
) {
    val colors = UntangleTheme.colors
    val resolvedStyle = if (textStyle.color.isUnspecified) textStyle.copy(color = colors.label.normal) else textStyle

    // shape은 배경에만 건다 — `clip`으로 걸면 콘텐츠까지 잘려, 패딩 없는 플레인 필드에서
    // pill 반경이 글자 좌우와 캐럿을 깎아낸다.
    Box(
        // 멀티라인은 상단부터 채운다 — 고정 높이 textarea에서 첫 줄이 가운데 떠 있으면 안 된다.
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
        modifier = modifier
            .background(backgroundColor, shape)
            .padding(contentPadding),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            maxLines = maxLines,
            textStyle = resolvedStyle,
            cursorBrush = SolidColor(cursorColor),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            decorationBox = { inner ->
                if (value.text.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.label.assistive,
                        style = placeholderStyle ?: textStyle,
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
            value = TextFieldValue(""),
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
            value = TextFieldValue("보고서 초안 마무리하기"),
            onValueChange = {},
            modifier = Modifier.padding(8.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleTextFieldPlainPreview() {
    UntangleTheme {
        UntangleTextField(
            value = TextFieldValue("30"),
            onValueChange = {},
            backgroundColor = Color.Transparent,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.padding(8.dp),
        )
    }
}
