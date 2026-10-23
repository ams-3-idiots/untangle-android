package com.untangle.feature.chat.presentation.component

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.util.RemoveChipOnImeDelete

/**
 * Figma TF/Aichat `196:20892`. 글 초안과 **IME 조합 범위는 이 바가 든다** — 바깥으로 나가는 값이 평문
 * [String]이라 조합 상태를 실을 수 없어, 보낸 뒤 필드를 비우는 것도 바의 몫이다. Enter는 줄바꿈이고 보내기는 버튼만 한다.
 */
@Composable
internal fun ChatInputBar(
    onSend: (String) -> Unit,
    placeholder: String,
    /** 글 앞에 놓인 할 일 칩의 제목, 순서대로. 칩이 있으면 글이 비어도 보낼 수 있다. */
    taskChips: List<String>,
    /** 커서 바로 앞 칩의 순번. 커서는 칩을 눌러 그 칩 뒤에 두고, 글 맨 앞이면 마지막 칩 뒤다. */
    onRemoveChip: (index: Int) -> Unit,
    /** 칩과 글이 모두 비었을 때 보내기 버튼 대신 그 자리에 그린다. */
    emptyAction: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    // 커서 앞에 놓인 칩 수. 칩 수 이상이면 커서는 글 안에 있다(토큰이 글 앞에만 오므로 글이 칩 사이에 들어가지 않는다).
    var chipCursor by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val cursor = chipCursor.coerceAtMost(taskChips.size)
    val inChips = cursor < taskChips.size
    val focusRequester = remember { FocusRequester() }
    // 글 커서가 맨 앞일 때의 지우기다. 앞에 칩이 없으면 false를 돌려 필드가 지우기를 받게 둔다.
    val removeChipBeforeCursor: () -> Boolean = {
        if (cursor == 0) {
            false
        } else {
            onRemoveChip(cursor - 1)
            chipCursor = cursor - 1
            true
        }
    }

    val submit: () -> Unit = {
        val trimmed = field.text.trim()
        if (trimmed.isNotEmpty() || taskChips.isNotEmpty()) {
            onSend(trimmed)
            field = TextFieldValue()
        }
    }

    // 반경은 1줄 높이의 절반으로 고정한다 — pill(50%)이면 여러 줄로 늘어날 때 모서리도 커진다.
    val fieldShape = RoundedCornerShape(UntangleTheme.dimens.space14 / 2)
    // 여러 줄이면 아래 끝을 두고 위로 늘어나고, 보내기 버튼은 아래쪽에 붙는다.
    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = modifier
            .fillMaxWidth()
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
            val caretColor = UntangleTheme.colors.primary.normal
            val caretAlpha = if (inChips) rememberBlink() else null
            taskChips.forEachIndexed { index, title ->
                ChatTaskChip(
                    title = title,
                    surface = ChatTaskChipSurface.Input,
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .chipCaret(
                            side = when {
                                caretAlpha == null -> null
                                cursor == index + 1 -> CaretSide.End
                                cursor == 0 && index == 0 -> CaretSide.Start
                                else -> null
                            },
                            color = caretColor,
                            alpha = { caretAlpha?.value ?: 0f },
                            gap = UntangleTheme.dimens.space1,
                        )
                        .clickable(interactionSource = null, indication = null) {
                            chipCursor = index + 1
                            field = field.copy(selection = TextRange.Zero)
                            focusRequester.requestFocus()
                        },
                )
            }
            RemoveChipOnImeDelete(onDeleteAtStart = removeChipBeforeCursor) {
                UntangleTextField(
                    value = field,
                    onValueChange = {
                        if (it.text != field.text || it.selection != field.selection) chipCursor = Int.MAX_VALUE
                        field = it
                    },
                    modifier = Modifier
                        .widthIn(min = FIELD_MIN_WIDTH_AFTER_CHIPS)
                        .weight(1f)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                chipCursor = Int.MAX_VALUE
                            }
                        }
                        .onPreviewKeyEvent {
                            it.type == KeyEventType.KeyDown && it.key == Key.Backspace &&
                                field.selection == TextRange.Zero && removeChipBeforeCursor()
                        },
                    cursorColor = if (inChips) Color.Transparent else caretColor,
                    placeholder = placeholder,
                    backgroundColor = Color.Transparent,
                    contentPadding = PaddingValues(
                        start = 0.dp,
                        end = UntangleTheme.dimens.space2,
                        top = UntangleTheme.dimens.space2,
                        bottom = UntangleTheme.dimens.space2,
                    ),
                    singleLine = false,
                    maxLines = MAX_LINES,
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
                contentDescription = stringResource(R.string.chat_cd_send),
                style = UntangleIconButtonStyle.Solid,
                size = UntangleTheme.dimens.space10,
                enabled = field.text.isNotBlank() || taskChips.isNotEmpty(),
                // 칩이 있으면 첫 줄(칩 줄) 옆에 둔다(Figma TF/Aichat · 할 일 칩).
                modifier = if (taskChips.isEmpty()) Modifier else Modifier.align(Alignment.Top),
            )
        }
    }
}

private const val MAX_LINES = 4

private enum class CaretSide { Start, End }

/** 칩 사이 커서를 칩 간격 가운데에 글 커서와 같은 폭으로 그린다. */
private fun Modifier.chipCaret(side: CaretSide?, color: Color, alpha: () -> Float, gap: Dp): Modifier =
    if (side == null) {
        this
    } else {
        drawWithContent {
            drawContent()
            val x = if (side == CaretSide.End) size.width + gap.toPx() / 2 else -gap.toPx() / 2
            drawLine(color.copy(alpha = alpha()), Offset(x, 0f), Offset(x, size.height), CARET_WIDTH.toPx())
        }
    }

@Composable
private fun rememberBlink(): State<Float> =
    rememberInfiniteTransition(label = "chipCaret").animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = CARET_BLINK_MILLIS * 2
                1f at 0
                1f at CARET_BLINK_MILLIS - 1
                0f at CARET_BLINK_MILLIS
            },
        ),
        label = "chipCaretAlpha",
    )

private val CARET_WIDTH = 2.dp
private const val CARET_BLINK_MILLIS = 500

/** 칩 뒤 같은 줄에 남은 폭이 이보다 좁으면 글은 다음 줄로 내려간다(Figma TF/Aichat · 할 일 칩의 Hint 폭). */
private val FIELD_MIN_WIDTH_AFTER_CHIPS = 210.dp

@Preview(showBackground = true)
@Composable
private fun ChatInputBarChipsPreview() {
    UntangleTheme {
        ChatInputBar(
            onSend = {},
            placeholder = "부탁할 말을 이어서 적어 보세요",
            taskChips = listOf("보고서 쓰기", "장보기"),
            onRemoveChip = {},
            emptyAction = null,
            modifier = Modifier.padding(UntangleTheme.dimens.space4),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ChatInputBarEmptyPreview() {
    UntangleTheme {
        ChatInputBar(
            onSend = {},
            placeholder = "무엇이든 적어 보세요",
            taskChips = emptyList(),
            onRemoveChip = {},
            emptyAction = null,
            modifier = Modifier.padding(UntangleTheme.dimens.space4),
        )
    }
}
