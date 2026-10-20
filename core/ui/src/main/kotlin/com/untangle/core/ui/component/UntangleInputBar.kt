package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R

/**
 * Figma TF/Aichat `196:20892`. 드래프트 소유가 두 모드다 — uncontrolled([value]/[onValueChange]
 * 둘 다 null)는 바가 자기 값만 들고, controlled(둘 다 non-null)는 호출부가 그 값을 함께 관찰하고
 * 바꿀 수도 있다(한쪽만 넘기면 `require` 실패 — 반쪽 controlled로 흘러가지 않는다).
 *
 * **IME 조합 범위는 두 모드 모두 이 바가 든다** — 바깥으로 오가는 값이 평문 [String]이라 조합
 * 상태를 실을 수 없다. 그래서 제출 후 필드를 비우는 것도 바의 몫이고(호출부가 자기 값을 비워도
 * 조합 중인 필드에는 닿지 못한다), 그 클리어를 [onValueChange]로 함께 알린다.
 *
 * [focusRequester]는 호출부가 포커스 시점을 정하는 seam이다. 바가 auto-focus 정책을 갖지 않는
 * 이유: 첫 프레임에 포커스하면 시트 진입 애니메이션과 키보드가 겹쳐 시트→키보드→시트로 보인다.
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
    /** 1이면 Enter = 전송(IME Send). 2 이상이면 Enter = 줄바꿈이고 전송은 버튼만 — 여러 줄 입력의 관례. */
    maxLines: Int = 1,
) {
    require((value == null) == (onValueChange == null)) {
        "UntangleInputBar controlled mode requires both value and onValueChange (or neither)."
    }

    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(value.orEmpty()))
    }

    if (onValueChange != null) {
        // 첫 실행은 복원된 필드를 바깥에 알린다 — 프로세스 데스 뒤 호출부는 빈 값으로 시작한다. 그 뒤로는
        // 바깥 값이 필드와 달라지면(호출부가 채운 글) 필드가 따르고 커서는 끝에 둔다.
        var synced by remember { mutableStateOf(false) }
        LaunchedEffect(value) {
            val external = value.orEmpty()
            if (!synced) {
                synced = true
                if (field.text != external) onValueChange(field.text)
            } else if (field.text != external) {
                field = TextFieldValue(external, TextRange(external.length))
            }
        }
    }

    val submit: () -> Unit = {
        val trimmed = field.text.trim()
        if (trimmed.isNotEmpty()) {
            onSend(trimmed)
            field = TextFieldValue()
            onValueChange?.invoke("")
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
                size = UntangleTheme.dimens.space12,
                enabled = enabled,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = UntangleTheme.dimens.space14)
                .clip(UntangleTheme.shapes.pill)
                .background(UntangleTheme.colors.background.basic)
                .border(
                    width = UntangleTheme.dimens.hairline,
                    color = UntangleTheme.colors.primary.light,
                    shape = UntangleTheme.shapes.pill,
                )
                .padding(end = UntangleTheme.dimens.space2),
        ) {
            UntangleTextField(
                value = field,
                onValueChange = {
                    field = it
                    onValueChange?.invoke(it.text)
                },
                modifier = Modifier.weight(1f),
                placeholder = placeholder,
                backgroundColor = Color.Transparent,
                keyboardOptions = KeyboardOptions(
                    imeAction = if (maxLines > 1) ImeAction.Default else ImeAction.Send,
                ),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                singleLine = maxLines == 1,
                maxLines = maxLines,
                enabled = enabled,
                focusRequester = focusRequester,
            )

            UntangleIconButton(
                icon = UntangleIcons.Send,
                onClick = submit,
                contentDescription = stringResource(R.string.ui_input_bar_cd_send),
                style = UntangleIconButtonStyle.Solid,
                size = UntangleTheme.dimens.space10,
                enabled = enabled && field.text.isNotBlank(),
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
            modifier = Modifier.padding(UntangleTheme.dimens.space4),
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
            modifier = Modifier.padding(UntangleTheme.dimens.space4),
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
            modifier = Modifier.padding(UntangleTheme.dimens.space4),
        )
    }
}
