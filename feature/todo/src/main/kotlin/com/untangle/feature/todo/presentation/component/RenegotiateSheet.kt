package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.contract.RenegotiationChoice
import com.untangle.feature.todo.presentation.contract.TodoContract

internal const val RENEGOTIATE_SPLIT_TEST_TAG = "renegotiate_split"
internal const val RENEGOTIATE_KEEP_TEST_TAG = "renegotiate_keep"

/** Figma 07 의 선택 버튼 높이 — UntangleButton 의 pill 과 다른 모양이라 여기서 그린다. */
private val ChoiceHeight = 56.dp

/**
 * 같은 카드를 그날 세 번 뒤로 보냈을 때의 물음. 문구 넷은 포맷 인자 없는 고정 문자열이고 정본은
 * Figma 07 이다 — 시트가 뜨는 지점이 3 하나뿐이라 '세 번째'를 변수로 만들면 언제나 같은 값이 된다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RenegotiateSheet(onIntent: (TodoContract.Intent) -> Unit) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    UntangleBottomSheet(onDismissRequest = { onIntent(TodoContract.Intent.CloseRenegotiation) }) {
        Text(
            text = stringResource(R.string.todo_renegotiate_title),
            style = UntangleTheme.typography.title2,
            color = colors.label.strong,
            modifier = Modifier.padding(top = dimens.space3),
        )
        Text(
            text = stringResource(R.string.todo_renegotiate_body),
            style = UntangleTheme.typography.body4,
            color = colors.label.neutral,
            modifier = Modifier.padding(top = dimens.space2),
        )
        ChoiceButton(
            text = stringResource(R.string.todo_renegotiate_split),
            onClick = { onIntent(TodoContract.Intent.AnswerRenegotiation(RenegotiationChoice.SPLIT)) },
            modifier = Modifier
                .padding(top = dimens.space6)
                .testTag(RENEGOTIATE_SPLIT_TEST_TAG),
        )
        ChoiceButton(
            text = stringResource(R.string.todo_renegotiate_keep),
            onClick = { onIntent(TodoContract.Intent.AnswerRenegotiation(RenegotiationChoice.KEEP)) },
            modifier = Modifier
                .padding(top = dimens.space3)
                .testTag(RENEGOTIATE_KEEP_TEST_TAG),
        )
    }
}

/** 흰 채움에 회색 보더의 선택 행. 두 답이 같은 무게다 — 어느 쪽도 primary 로 밀지 않는다. */
@Composable
private fun ChoiceButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.lg
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(ChoiceHeight)
            .pressScaleClickable(onClick = onClick)
            .clip(shape)
            .background(colors.background.basic)
            .border(UntangleTheme.dimens.hairline, colors.label.disable, shape),
    ) {
        Text(
            text = text,
            style = UntangleTheme.typography.body1,
            color = colors.label.strong,
        )
    }
}

