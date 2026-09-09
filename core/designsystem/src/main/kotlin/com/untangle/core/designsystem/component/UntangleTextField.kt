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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.text.TextRange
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
    value: String,
    onValueChange: (String) -> Unit,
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
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
) {
    val colors = UntangleTheme.colors
    val resolvedStyle = if (textStyle.color.isUnspecified) textStyle.copy(color = colors.label.normal) else textStyle

    // 필드 안에서는 [TextFieldValue]를 든다. String 오버로드는 IME 조합 범위를 들고 있지 않아,
    // 한글을 조합하는 중에 개행이 들어가면 조합 중이던 글자가 다음 줄에 한 번 더 커밋된다.
    // 바깥 값이 달라졌을 때만 되받고(전송 후 비우기 등) 커서는 문자열 길이 안으로 접는다.
    var fieldValue by remember { mutableStateOf(TextFieldValue(value)) }
    if (fieldValue.text != value) {
        fieldValue = fieldValue.copy(
            text = value,
            selection = TextRange(
                fieldValue.selection.start.coerceIn(0, value.length),
                fieldValue.selection.end.coerceIn(0, value.length),
            ),
        )
    }
    // shape은 배경에만 건다 — `clip`으로 걸면 콘텐츠까지 잘려, 패딩 없는 플레인 필드에서
    // pill 반경이 글자 좌우와 캐럿을 깎아낸다.
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .background(backgroundColor, shape)
            .padding(contentPadding),
    ) {
        BasicTextField(
            value = fieldValue,
            onValueChange = {
                fieldValue = it
                onValueChange(it.text)
            },
            enabled = enabled,
            singleLine = singleLine,
            textStyle = resolvedStyle,
            cursorBrush = SolidColor(cursorColor),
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

@Preview(showBackground = true)
@Composable
private fun UntangleTextFieldPlainPreview() {
    UntangleTheme {
        UntangleTextField(
            value = "30",
            onValueChange = {},
            backgroundColor = Color.Transparent,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.padding(8.dp),
        )
    }
}
