package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTaskMentionChip
import com.untangle.core.designsystem.component.UntangleTaskMentionSurface
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R

/**
 * Figma TF/Aichat `196:20892`. 드래프트 소유가 두 모드다 — uncontrolled([value]/[onValueChange]
 * 둘 다 null)는 바가 자기 값만 들고, controlled(둘 다 non-null)는 호출부가 그 값을 함께 관찰한다
 * (한쪽만 넘기면 `require` 실패 — 반쪽 controlled로 흘러가지 않는다).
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
    /** 필드가 비었을 때 전송 버튼 대신 그 자리에 그린다. null이면 빈 필드에도 비활성 전송 버튼이 보인다. */
    emptyAction: (@Composable () -> Unit)? = null,
    /** 글 앞에 놓인 할 일 칩의 제목, 순서대로. 칩이 있으면 글이 비어도 보낼 수 있다. */
    taskChips: List<String> = emptyList(),
    /** 커서가 글 맨 앞일 때 지우기를 누르면 마지막 칩을 지운다. */
    onRemoveLastChip: () -> Unit = {},
) {
    require((value == null) == (onValueChange == null)) {
        "UntangleInputBar controlled mode requires both value and onValueChange (or neither)."
    }

    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(value.orEmpty()))
    }

    val submit: () -> Unit = {
        val trimmed = field.text.trim()
        if (trimmed.isNotEmpty() || taskChips.isNotEmpty()) {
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
                contentDescription = stringResource(R.string.ui_cd_add),
                style = UntangleIconButtonStyle.Neutral,
                size = UntangleTheme.dimens.space12,
                enabled = enabled,
            )
        }

        // 반경은 1줄 높이의 절반으로 고정한다 — pill(50%)이면 여러 줄로 늘어날 때 모서리도 커진다.
        val fieldShape = RoundedCornerShape(UntangleTheme.dimens.space14 / 2)
        // 여러 줄이면 아래 끝을 두고 위로 늘어나고, 보내기 버튼은 아래쪽에 붙는다.
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = UntangleTheme.dimens.space14)
                .clip(fieldShape)
                .background(UntangleTheme.colors.background.basic)
                .border(
                    width = UntangleTheme.dimens.hairline,
                    color = UntangleTheme.colors.primary.light,
                    shape = fieldShape,
                )
                .padding(end = UntangleTheme.dimens.space2, top = UntangleTheme.dimens.space2, bottom = UntangleTheme.dimens.space2),
        ) {
            // 칩이 없어도 같은 FlowRow에 둔다 — 칩 유무로 필드의 자리가 바뀌면 필드가 다시 만들어져 포커스와 키보드를 잃는다.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
                verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
                modifier = Modifier
                    .weight(1f)
                    .align(Alignment.CenterVertically)
                    .padding(start = UntangleTheme.dimens.space5),
            ) {
                taskChips.forEach { UntangleTaskMentionChip(it, UntangleTaskMentionSurface.Input, Modifier.align(Alignment.CenterVertically)) }
                RemoveChipOnImeDelete(enabled = taskChips.isNotEmpty(), onRemoveLastChip = onRemoveLastChip) {
                    UntangleTextField(
                        value = field,
                        onValueChange = {
                            field = it
                            onValueChange?.invoke(it.text)
                        },
                        modifier = Modifier
                            .widthIn(min = FIELD_MIN_WIDTH_AFTER_CHIPS)
                            .weight(1f)
                            .onPreviewKeyEvent {
                                val removesChip = taskChips.isNotEmpty() && it.type == KeyEventType.KeyDown &&
                                    it.key == Key.Backspace && field.selection == TextRange.Zero
                                if (removesChip) onRemoveLastChip()
                                removesChip
                            },
                        placeholder = placeholder,
                        backgroundColor = Color.Transparent,
                        contentPadding = PaddingValues(
                            start = 0.dp,
                            end = UntangleTheme.dimens.space2,
                            top = UntangleTheme.dimens.space2,
                            bottom = UntangleTheme.dimens.space2,
                        ),
                        keyboardOptions = KeyboardOptions(
                            imeAction = if (maxLines > 1) ImeAction.Default else ImeAction.Send,
                        ),
                        keyboardActions = KeyboardActions(onSend = { submit() }),
                        singleLine = maxLines == 1,
                        maxLines = maxLines,
                        enabled = enabled,
                        focusRequester = focusRequester,
                    )
                }
            }

            if (emptyAction != null && field.text.isEmpty() && taskChips.isEmpty()) {
                emptyAction()
            } else {
                UntangleIconButton(
                    icon = UntangleIcons.Send,
                    onClick = submit,
                    contentDescription = stringResource(R.string.ui_input_bar_cd_send),
                    style = UntangleIconButtonStyle.Solid,
                    size = UntangleTheme.dimens.space10,
                    enabled = enabled && (field.text.isNotBlank() || taskChips.isNotEmpty()),
                    // 칩이 있으면 첫 줄(칩 줄) 옆에 둔다(Figma TF/Aichat · 할 일 칩).
                    modifier = if (taskChips.isEmpty()) Modifier else Modifier.align(Alignment.Top),
                )
            }
        }
    }
}

/**
 * 소프트 키보드의 지우기는 키 이벤트가 아니라 `InputConnection`의 삭제 명령으로 오기도 한다. 커서 앞에 글이
 * 없으면 그 명령은 필드 값을 바꾸지 못해 `onValueChange`로도 보이지 않으므로, 연결에서 가로채 마지막 칩을 지운다.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun RemoveChipOnImeDelete(enabled: Boolean, onRemoveLastChip: () -> Unit, content: @Composable () -> Unit) {
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnRemove by rememberUpdatedState(onRemoveLastChip)
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            nextHandler.startInputMethod(
                PlatformTextInputMethodRequest { outAttributes ->
                    object : InputConnectionWrapper(request.createInputConnection(outAttributes), false) {
                        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean =
                            removesChip(beforeLength) || super.deleteSurroundingText(beforeLength, afterLength)

                        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean =
                            removesChip(beforeLength) || super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)

                        private fun InputConnection.removesChip(beforeLength: Int): Boolean {
                            val atStart = getTextBeforeCursor(1, 0).isNullOrEmpty() && getSelectedText(0).isNullOrEmpty()
                            val removes = currentEnabled && beforeLength > 0 && atStart
                            if (removes) currentOnRemove()
                            return removes
                        }
                    }
                },
            )
        },
        content = content,
    )
}

/** 칩 뒤 같은 줄에 남은 폭이 이보다 좁으면 글은 다음 줄로 내려간다(Figma TF/Aichat · 할 일 칩의 Hint 폭). */
private val FIELD_MIN_WIDTH_AFTER_CHIPS = 210.dp

@Preview(showBackground = true)
@Composable
private fun UntangleInputBarChipsPreview() {
    UntangleTheme {
        UntangleInputBar(
            onSend = {},
            placeholder = "부탁할 말을 이어서 적어 보세요",
            taskChips = listOf("보고서 쓰기", "장보기"),
            modifier = Modifier.padding(UntangleTheme.dimens.space4),
        )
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
