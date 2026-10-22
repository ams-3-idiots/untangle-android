package com.untangle.feature.chat.presentation.component

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.BundleAnswer
import com.untangle.feature.chat.presentation.contract.BundlePanel
import com.untangle.feature.chat.presentation.contract.BundleProgressUiState
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.answerText
import com.untangle.feature.chat.presentation.contract.state.QuestionUiState

/** Figma Ask/Panel `2415:61104` — 입력바 자리에 서며, 접히면 한 줄(`2415:61098`)이 된다. */
@Composable
internal fun QuestionBundlePanel(
    questions: List<QuestionUiState>,
    progress: BundleProgressUiState,
    onIntent: (ChatContract.Intent) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (progress.panel == BundlePanel.FOLDED) {
        FoldedBundle(
            count = questions.size,
            answered = progress.answers.values.count { it.answerText() != null },
            onExpand = { onIntent(ChatContract.Intent.ChangeBundlePanel(BundlePanel.OPEN)) },
            modifier = modifier,
        )
    } else {
        ExpandedBundle(questions, progress, onIntent, onDone, modifier)
    }
}

@Composable
private fun ExpandedBundle(
    questions: List<QuestionUiState>,
    progress: BundleProgressUiState,
    onIntent: (ChatContract.Intent) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val shape = UntangleTheme.shapes.card
    val index = progress.index
    val question = questions[index]
    val answer = progress.answers[index]
    val multiple = questions.size > 1
    val last = index == questions.lastIndex
    Column(
        verticalArrangement = Arrangement.spacedBy(dimens.space1),
        modifier = modifier
            .clip(shape)
            .background(colors.background.basic)
            .border(dimens.hairline, colors.line.normal, shape)
            .padding(start = dimens.space3, end = dimens.space3, top = dimens.space2, bottom = dimens.space4),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            if (multiple) {
                HeaderButton(UntangleIcons.ArrowLeft, R.string.chat_bundle_cd_previous, enabled = index > 0) {
                    onIntent(ChatContract.Intent.ShowBundleQuestion(index - 1))
                }
                Text(
                    text = stringResource(R.string.chat_bundle_page, index + 1, questions.size),
                    style = UntangleTheme.typography.caption1,
                    color = colors.label.neutral,
                )
                HeaderButton(UntangleIcons.ArrowRight, R.string.chat_bundle_cd_next, enabled = !last) {
                    onIntent(ChatContract.Intent.ShowBundleQuestion(index + 1))
                }
            }
            Spacer(Modifier.weight(1f))
            HeaderButton(UntangleIcons.ArrowDown, R.string.chat_bundle_cd_fold) {
                onIntent(ChatContract.Intent.ChangeBundlePanel(BundlePanel.FOLDED))
            }
            HeaderButton(UntangleIcons.X, R.string.chat_bundle_cd_close) {
                onIntent(ChatContract.Intent.ChangeBundlePanel(BundlePanel.CLOSED))
            }
        }
        if (multiple) BundleProgressBar(count = questions.size, progress = progress)
        Column(
            verticalArrangement = Arrangement.spacedBy(dimens.space4),
            modifier = Modifier.padding(horizontal = dimens.space2),
        ) {
            Text(text = question.text, style = UntangleTheme.typography.body1, color = colors.label.strong)
            Column(verticalArrangement = Arrangement.spacedBy(dimens.space2)) {
                question.options.forEach { option ->
                    key(option) {
                        ChoicePill(
                            label = option,
                            onClick = { onIntent(ChatContract.Intent.AnswerBundleQuestion(BundleAnswer.Option(option))) },
                            selected = answer == BundleAnswer.Option(option),
                        )
                    }
                }
                // 질문이 바뀌면 그 질문에 남긴 글로 다시 시작한다.
                key(progress.key, index) {
                    WriteChip(
                        answer = answer,
                        onWrite = { onIntent(ChatContract.Intent.AnswerBundleQuestion(BundleAnswer.Written(it))) },
                        onImeDone = { if (!last) onIntent(ChatContract.Intent.ShowBundleQuestion(index + 1)) },
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.chat_bundle_skip),
                    style = UntangleTheme.typography.body3,
                    color = colors.label.neutral,
                    modifier = Modifier
                        .pressScaleClickable(
                            onClick = { onIntent(ChatContract.Intent.AnswerBundleQuestion(BundleAnswer.Skipped)) },
                        )
                        .padding(end = dimens.space3, top = dimens.space3, bottom = dimens.space3),
                )
                if (last) {
                    UntangleButton(
                        text = stringResource(R.string.chat_bundle_done),
                        onClick = onDone,
                        size = UntangleButtonSize.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderButton(
    icon: ImageVector,
    @StringRes contentDescription: Int,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    UntangleIconButton(
        icon = icon,
        onClick = onClick,
        contentDescription = stringResource(contentDescription),
        style = UntangleIconButtonStyle.Plain,
        size = UntangleTheme.dimens.space10,
        enabled = enabled,
    )
}

/** 답한 질문은 진하게, 지금 질문은 연하게, 나머지(건너뜀 포함)는 회색이다. */
@Composable
private fun BundleProgressBar(count: Int, progress: BundleProgressUiState) {
    val colors = UntangleTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.space2),
    ) {
        repeat(count) { i ->
            val color = when {
                progress.answers[i].answerText() != null -> colors.primary.strong
                i == progress.index -> colors.primary.light
                else -> colors.line.normal
            }
            Box(
                Modifier
                    .weight(1f)
                    .height(UntangleTheme.dimens.space1)
                    .background(color, UntangleTheme.shapes.pill),
            )
        }
    }
}

/**
 * Figma Chip/Choice 직접 작성 `2414:60188`. 글은 IME 조합이 끊기지 않게 이 칸이 들고, 바뀔 때마다 VM에
 * 올려 접기·닫기를 지나도 남긴다. 선택지를 고르면 적던 글을 비운다.
 */
@Composable
private fun WriteChip(
    answer: BundleAnswer?,
    onWrite: (String) -> Unit,
    onImeDone: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.pill
    var value by remember { mutableStateOf(TextFieldValue((answer as? BundleAnswer.Written)?.text.orEmpty())) }
    LaunchedEffect(answer) {
        if (answer is BundleAnswer.Option) value = TextFieldValue()
    }
    val filled = answer is BundleAnswer.Written && answer.answerText() != null
    BasicTextField(
        value = value,
        onValueChange = {
            val next = it.copy(text = it.text.take(WRITE_MAX_LENGTH))
            if (next.text != value.text) onWrite(next.text)
            value = next
        },
        singleLine = true,
        textStyle = UntangleTheme.typography.caption1.copy(color = colors.label.strong),
        cursorBrush = SolidColor(colors.primary.normal),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onImeDone() }),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { field ->
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .clip(shape)
                    .background(if (filled) colors.background.lightViolet else colors.background.basic)
                    .border(UntangleTheme.dimens.hairline, if (filled) colors.primary.normal else colors.primary.light, shape)
                    .padding(horizontal = UntangleTheme.dimens.space5, vertical = UntangleTheme.dimens.space3),
            ) {
                if (value.text.isEmpty()) {
                    Text(
                        text = stringResource(R.string.chat_bundle_write),
                        style = UntangleTheme.typography.caption1,
                        color = colors.label.secondary,
                    )
                }
                field()
            }
        },
    )
}

@Composable
private fun FoldedBundle(
    count: Int,
    answered: Int,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.pill
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(UntangleTheme.dimens.space10)
            .clip(shape)
            .background(colors.background.basic)
            .border(UntangleTheme.dimens.hairline, colors.primary.light, shape)
            .padding(start = UntangleTheme.dimens.space5, end = UntangleTheme.dimens.space2),
    ) {
        Text(
            text = stringResource(R.string.chat_bundle_folded, count, answered),
            style = UntangleTheme.typography.body3,
            color = colors.label.strong,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxHeight()
                .pressScaleClickable(onClick = onExpand)
                .padding(horizontal = UntangleTheme.dimens.space3),
        ) {
            Text(
                text = stringResource(R.string.chat_bundle_expand),
                style = UntangleTheme.typography.caption1,
                color = colors.primary.strong,
            )
            Icon(
                imageVector = UntangleIcons.ArrowUp,
                contentDescription = null,
                tint = colors.primary.strong,
                modifier = Modifier.size(UntangleIconSize.medium),
            )
        }
    }
}

/** Figma `2397:59665` — 닫은 묶음을 AI 말풍선 열 아래에서 다시 연다. */
@Composable
internal fun BundleReopenLink(count: Int, onClick: () -> Unit, enabled: Boolean = true) {
    val color = UntangleTheme.colors.primary.strong
    AiAttachmentRow {
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .pressScaleClickable(onClick = onClick, enabled = enabled)
                .padding(vertical = UntangleTheme.dimens.space3),
        ) {
            Text(
                text = stringResource(R.string.chat_bundle_reopen, count),
                style = UntangleTheme.typography.caption1,
                color = color,
            )
            Icon(
                imageVector = UntangleIcons.ArrowRight,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(UntangleIconSize.medium),
            )
        }
    }
}

private const val WRITE_MAX_LENGTH = 200

private val PreviewQuestions = listOf(
    QuestionUiState("이사 날짜는 정해졌어요?", listOf("이번 주말이에요", "아직 몰라요")),
    QuestionUiState("이번 주에 가장 급한 건 뭐예요?", listOf("논문 초안", "이사 준비")),
    QuestionUiState("하루에 얼마나 쓸 수 있어요?", listOf("1시간 이하", "2~3시간", "반나절 이상")),
)

@Preview(showBackground = true)
@Composable
private fun QuestionBundlePanelPreview() {
    UntangleTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space4),
            modifier = Modifier.padding(UntangleTheme.dimens.space6),
        ) {
            QuestionBundlePanel(
                questions = PreviewQuestions,
                progress = BundleProgressUiState(
                    key = "c" to "a",
                    index = 2,
                    answers = mapOf(0 to BundleAnswer.Option("이번 주말이에요"), 2 to BundleAnswer.Option("2~3시간")),
                ),
                onIntent = {},
                onDone = {},
            )
            QuestionBundlePanel(
                questions = PreviewQuestions,
                progress = BundleProgressUiState(key = "c" to "a", panel = BundlePanel.FOLDED),
                onIntent = {},
                onDone = {},
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
