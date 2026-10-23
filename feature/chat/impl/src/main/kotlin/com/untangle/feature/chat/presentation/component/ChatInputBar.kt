package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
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
    /** 커서가 글 맨 앞일 때 지우기를 누르면 마지막 칩을 지운다. */
    onRemoveLastChip: () -> Unit,
    /** 칩과 글이 모두 비었을 때 보내기 버튼 대신 그 자리에 그린다. */
    emptyAction: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }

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
            taskChips.forEach { ChatTaskChip(it, ChatTaskChipSurface.Input, Modifier.align(Alignment.CenterVertically)) }
            RemoveChipOnImeDelete(enabled = taskChips.isNotEmpty(), onRemoveLastChip = onRemoveLastChip) {
                UntangleTextField(
                    value = field,
                    onValueChange = { field = it },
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
                    singleLine = false,
                    maxLines = MAX_LINES,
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
            onRemoveLastChip = {},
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
            onRemoveLastChip = {},
            emptyAction = null,
            modifier = Modifier.padding(UntangleTheme.dimens.space4),
        )
    }
}
