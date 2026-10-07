package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.repository.FeedbackRepository.Companion.MAX_INPUT_LENGTH
import com.untangle.feature.todo.presentation.contract.state.FeedbackStageUiState

private val FeedbackInputMinHeight = 120.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedbackSheet(
    stage: FeedbackStageUiState,
    onSend: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    UntangleBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
            modifier = Modifier
                .fillMaxWidth()
                .imePadding(),
        ) {
            if (stage == FeedbackStageUiState.Done) {
                ThanksScene(onDismiss = onDismiss)
            } else {
                AskScene(stage = stage, onSend = onSend)
            }
        }
    }
}

@Composable
private fun AskScene(
    stage: FeedbackStageUiState,
    onSend: (String) -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    // 전송 실패로 요청 장면에 돌아왔을 때 적은 글이 남아 있어야 다시 보낼 수 있다.
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }

    Text(
        text = stringResource(R.string.todo_feedback_title),
        style = typography.title3,
        color = colors.label.strong,
    )
    UntangleTextField(
        value = draft,
        onValueChange = { value ->
            draft = if (value.text.length <= MAX_INPUT_LENGTH) {
                value
            } else {
                TextFieldValue(value.text.take(MAX_INPUT_LENGTH), TextRange(MAX_INPUT_LENGTH))
            }
        },
        placeholder = stringResource(R.string.todo_feedback_placeholder),
        shape = UntangleTheme.shapes.md,
        backgroundColor = colors.background.darkgray,
        singleLine = false,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = FeedbackInputMinHeight),
    )
    Text(
        text = stringResource(R.string.todo_feedback_notice),
        style = typography.caption2,
        color = colors.label.alternative,
    )
    UntangleButton(
        text = stringResource(R.string.todo_feedback_send),
        onClick = { onSend(draft.text) },
        modifier = Modifier.fillMaxWidth(),
        enabled = draft.text.isNotBlank() && stage == FeedbackStageUiState.Ask,
    )
}

@Composable
private fun ThanksScene(onDismiss: () -> Unit) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography

    Text(
        text = stringResource(R.string.todo_feedback_done_title),
        style = typography.title3,
        color = colors.label.strong,
    )
    Text(
        text = stringResource(R.string.todo_feedback_done_body),
        style = typography.body2,
        color = colors.label.neutral,
    )
    Text(
        text = stringResource(R.string.todo_feedback_done_hint),
        style = typography.caption2,
        color = colors.label.alternative,
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.lg)
            .background(colors.background.lightViolet)
            .padding(horizontal = UntangleTheme.dimens.space4, vertical = UntangleTheme.dimens.space3),
    ) {
        Text(
            text = stringResource(R.string.todo_feedback_done_route),
            style = typography.subtitle2,
            color = colors.primary.dark,
        )
    }
    UntangleButton(
        text = stringResource(R.string.todo_edit_cd_close),
        onClick = onDismiss,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Preview(showBackground = true)
@Composable
private fun FeedbackAskPreview() {
    UntangleTheme {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3)) {
            AskScene(stage = FeedbackStageUiState.Ask, onSend = {})
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun FeedbackThanksPreview() {
    UntangleTheme {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3)) {
            ThanksScene(onDismiss = {})
        }
    }
}
