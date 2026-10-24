package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.LocalUntangleColors
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.constants.parseBundleAnswer
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.ReportTargetUiState
import com.untangle.feature.chat.presentation.util.plannedDateLine
import java.time.LocalDate

internal val BubbleMaxWidth = 267.dp

/**
 * @param previous 바로 앞 턴 — 연속 AI 발화를 아바타 하나 아래로 묶는 판정에만 쓴다.
 * @param turnId 카드가 속한 턴의 결과 버블 id. non-null이면 카드 아래 👍/신고 행이 붙는다.
 * @param onEditCard 쪼개기 카드 연필 — 「할 일 수정」 시트를 여는 카드 id. 시트가 자체 window라
 *   여닫는 상태는 화면이 든다.
 */
@Composable
internal fun ChatMessageItem(
    message: MessageUiState,
    previous: MessageUiState?,
    turnId: String?,
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    onEditCard: (String) -> Unit = {},
) {
    when (message) {
        is MessageUiState.Ai -> {
            val briefing = message.briefing
            if (briefing == null) {
                AiMessage(message.text, showAvatar = previous !is MessageUiState.Ai)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
                    AiMessage(message.text, showAvatar = previous !is MessageUiState.Ai)
                    AiAttachmentRow { BriefingCard(briefing, Modifier.widthIn(max = BubbleMaxWidth)) }
                }
            }
        }
        is MessageUiState.User -> {
            val answers = remember(message.text) { parseBundleAnswer(message.text) }
            if (answers == null) UserMessage(message.text) else BundleAnswerMessage(answers)
        }
        MessageUiState.Typing -> TypingIndicator()
        is MessageUiState.DumpCard -> CardTurn(turnId, message, state, onIntent) {
            DumpCardView(
                card = message,
                onToggle = { taskId ->
                    onIntent(ChatContract.Intent.ToggleDumpItem(message.id, taskId))
                },
                onSave = { onIntent(ChatContract.Intent.SaveDumpCard(message.id)) },
            )
        }
        is MessageUiState.SplitCard -> CardTurn(turnId, message, state, onIntent) {
            SplitCardView(
                card = message,
                onEdit = { onEditCard(message.id) },
                onSave = { onIntent(ChatContract.Intent.SaveSplitCard(message.id)) },
                onSplitMore = { onIntent(ChatContract.Intent.SplitMore(message.id)) },
            )
        }
        is MessageUiState.System -> SystemLine(message.text)
        is MessageUiState.SaveNotice -> SaveNoticeMessage(message, onIntent)
        is MessageUiState.ProposalCard -> AiAttachmentRow {
            Box(modifier = Modifier.widthIn(max = BubbleMaxWidth)) {
                ProposalCardView(
                    card = message,
                    onDecide = { accept -> onIntent(ChatContract.Intent.DecideProposal(message.id, accept)) },
                    onUndo = { onIntent(ChatContract.Intent.UndoProposal(message.id)) },
                )
            }
        }
    }
}

@Composable
private fun SaveNoticeMessage(notice: MessageUiState.SaveNotice, onIntent: (ChatContract.Intent) -> Unit) {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }
    val placed = context.plannedDateLine(notice.plannedFor, notice.plannedTime, notice.estimatedMinutes, today)
    AiRow {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3)) {
            AiBubble(
                if (placed == null) {
                    stringResource(R.string.chat_save_notice_todo)
                } else {
                    stringResource(R.string.chat_save_notice_placed, placed.toList().filterNotNull().joinToString(" "))
                },
            )
            LinkChip(
                label = stringResource(
                    if (placed == null) R.string.chat_save_notice_open_todo else R.string.chat_save_notice_open_plan,
                ),
                onClick = { onIntent(ChatContract.Intent.OpenPlacement(notice.plannedFor.takeIf { placed != null })) },
            )
        }
    }
}

/** Figma `Chip/Link` — 테두리 violet/200에는 슬롯이 없어 [ChoicePill]처럼 primary.light로 그린다. */
@Composable
private fun LinkChip(label: String, onClick: () -> Unit) {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.pill
    Text(
        text = label,
        style = UntangleTheme.typography.body3,
        color = colors.label.strong,
        modifier = Modifier
            .pressScaleClickable(onClick = onClick, role = Role.Button)
            .clip(shape)
            .background(colors.background.basic)
            .border(UntangleTheme.dimens.hairline, colors.primary.light, shape)
            .padding(horizontal = UntangleTheme.dimens.space4, vertical = UntangleTheme.dimens.space2),
    )
}

/**
 * 카드 + 그 턴의 👍/신고 — 카드는 tasks 턴의 답이라 피드백이 붙는 유일한 자리다(결정 11).
 * 카드는 AI 말풍선과 같은 들여쓰기·같은 최대 폭으로 선다(정본 T1·T4 — 한 턴의 답이라 버블에 딸린다).
 */
@Composable
private fun CardTurn(
    turnId: String?,
    message: MessageUiState,
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    card: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
        AiAttachmentRow { Box(modifier = Modifier.widthIn(max = BubbleMaxWidth)) { card() } }
        if (turnId != null) FeedbackRow(id = turnId, target = message, state = state, onIntent = onIntent)
    }
}

/** 중앙 시스템 라인 — AI 발화가 아니라 아바타도 👍/신고도 붙지 않는다. */
@Composable
private fun SystemLine(text: String) {
    Text(
        text = text,
        style = UntangleTheme.typography.caption2,
        color = UntangleTheme.colors.label.alternative,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * 인사 아래 진입 칩 2개(디자인 Chip/Quick-Int) — [쪼개기]는 쪼갤 것이 있을 때만.
 *
 * 보라 라벨은 `label.neutral` 슬롯을 이 서브트리에서만 바꿔 얻는다. `UntangleChip`이 라벨 색
 * 파라미터를 갖지 않고, 아톰 시그니처 변경은 전 피처 소비처를 건드리기 때문이다
 * (`UntangleDialog(destructive)`가 쓰는 것과 같은 수법).
 */
@Composable
internal fun ChatEntryChips(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    AiAttachmentRow {
        Row(horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
            UntangleChip(
                text = stringResource(R.string.chat_chip_dump),
                onClick = { onIntent(ChatContract.Intent.TapDumpChip()) },
                style = UntangleChipStyle.Neutral,
                leadingIcon = UntangleIcons.Message,
            )
            if (state.splitChipVisible) {
                CompositionLocalProvider(
                    LocalUntangleColors provides
                        colors.copy(label = colors.label.copy(neutral = colors.primary.normal)),
                ) {
                    UntangleChip(
                        text = stringResource(R.string.chat_chip_split),
                        onClick = { onIntent(ChatContract.Intent.TapSplitChip) },
                        style = UntangleChipStyle.Neutral,
                        leadingIcon = UntangleIcons.Scissors,
                    )
                }
            }
        }
    }
}

/** 전폭 선택 pill 목록(디자인 Chip/Choice) — 쪼개기 후보·서버 선택지가 공유한다. */
@Composable
internal fun ChoicePillList(
    labels: List<String>,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3)) {
        labels.forEach { label ->
            key(label) { ChoicePill(label = label, onClick = { onSelect(label) }) }
        }
    }
}

/**
 * 탭 = 즉시 전송인 자리에서는 pressed 하이라이트가 순간 피드백일 뿐이다. 질문 묶음 패널은 고른 답을
 * [selected]로 남긴다(Figma Chip/Choice 선택됨 `2414:60182`).
 */
@Composable
internal fun ChoicePill(
    label: String,
    onClick: () -> Unit,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.pill
    val interaction = remember { MutableInteractionSource() }
    val highlighted = selected || interaction.collectIsPressedAsState().value
    Row(
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (highlighted) colors.background.lightViolet else colors.background.basic)
            .border(
                width = UntangleTheme.dimens.hairline,
                color = if (highlighted) colors.primary.normal else colors.primary.light,
                shape = shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = UntangleTheme.dimens.space5, vertical = UntangleTheme.dimens.space3),
    ) {
        Text(
            text = label,
            style = UntangleTheme.typography.caption1,
            color = colors.label.strong,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = UntangleIcons.Check,
                contentDescription = null,
                tint = colors.primary.normal,
                modifier = Modifier.size(UntangleIconSize.small),
            )
        }
    }
}

@Composable
private fun TangleAvatar() {
    TangleFace(
        eyesUp = false,
        modifier = Modifier.clip(CircleShape),
        size = UntangleTheme.dimens.space10,
    )
}

@Composable
internal fun AiRow(showAvatar: Boolean = true, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        verticalAlignment = Alignment.Top,
    ) {
        // 아바타를 뺄 때도 자리는 남긴다 — 묶인 버블의 좌측 정렬이 첫 버블과 어긋나면 안 된다.
        if (showAvatar) TangleAvatar() else Box(Modifier.size(UntangleTheme.dimens.space10))
        content()
    }
}

@Composable
internal fun AiAttachmentRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        Box(Modifier.size(UntangleTheme.dimens.space10))
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun AiBubble(text: String) {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.sm.copy(topStart = CornerSize(0.dp))
    Box(
        modifier = Modifier
            .widthIn(max = BubbleMaxWidth)
            .clip(shape)
            .background(colors.background.basic)
            .padding(UntangleTheme.dimens.space3),
    ) {
        Text(text = text, style = UntangleTheme.typography.body4, color = colors.label.neutral)
    }
}

@Composable
internal fun AiMessage(text: String, showAvatar: Boolean = true) {
    AiRow(showAvatar = showAvatar) { AiBubble(text) }
}

// bold는 완료 마커지 disabled가 아니다 — 재신고 탭은 계속 모달을 열고 a11y 라벨만 바뀐다.
@Composable
private fun FeedbackRow(
    id: String,
    target: MessageUiState,
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val thumbedUp = id in state.thumbsUpIds
    val reported = id in state.reportedIds
    AiAttachmentRow {
        Row(horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
            Icon(
                imageVector = if (thumbedUp) UntangleIcons.ThumbsUpBold else UntangleIcons.ThumbsUp,
                contentDescription = stringResource(R.string.chat_feedback_cd_thumbs_up),
                tint = if (thumbedUp) colors.label.strong else colors.label.assistive,
                modifier = Modifier
                    .size(16.dp)
                    .pressScaleClickable(onClick = { onIntent(ChatContract.Intent.ThumbsUp(ReportTargetUiState(id, target))) }),
            )
            Icon(
                imageVector = if (reported) UntangleIcons.ThumbsDownBold else UntangleIcons.ThumbsDown,
                contentDescription = if (reported) {
                    stringResource(R.string.chat_feedback_cd_reported)
                } else {
                    stringResource(R.string.chat_report_sheet_title)
                },
                tint = if (reported) colors.label.strong else colors.label.assistive,
                modifier = Modifier
                    .size(16.dp)
                    .pressScaleClickable(
                        onClick = {
                            onIntent(ChatContract.Intent.ReportMessage(ReportTargetUiState(turnId = id, message = target)))
                        },
                    ),
            )
        }
    }
}

@Composable
internal fun UserMessage(text: String) {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.sm.copy(bottomEnd = CornerSize(0.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = BubbleMaxWidth)
                .clip(shape)
                .background(colors.primary.normal)
                .padding(UntangleTheme.dimens.space3),
        ) {
            Text(text = text, style = UntangleTheme.typography.body4, color = colors.staticWhite)
        }
    }
}

/** Figma Chat/Answers `2396:59440` — 저장은 평문이고, 묶음 답 형식으로 읽힐 때만 질문과 답을 나눠 그린다. */
@Composable
private fun BundleAnswerMessage(answers: List<Pair<String, String>>) {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.sm.copy(bottomEnd = CornerSize(0.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(AnswerBlockGap),
            modifier = Modifier
                .widthIn(max = BubbleMaxWidth)
                .clip(shape)
                .background(colors.primary.normal)
                .padding(UntangleTheme.dimens.space3),
        ) {
            answers.forEach { (question, answer) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = question,
                        style = UntangleTheme.typography.caption2,
                        color = colors.staticWhite.copy(alpha = QUESTION_ALPHA),
                    )
                    Text(text = answer, style = UntangleTheme.typography.body3, color = colors.staticWhite)
                }
            }
        }
    }
}

private val AnswerBlockGap = 10.dp
private const val QUESTION_ALPHA = 0.8f

@Composable
internal fun TypingIndicator() {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.sm.copy(topStart = CornerSize(0.dp))
    AiRow {
        Box(
            modifier = Modifier
                .clip(shape)
                .background(colors.background.basic)
                .padding(
                    start = UntangleTheme.dimens.space3,
                    end = UntangleTheme.dimens.space3,
                    top = UntangleTheme.dimens.space4,
                    bottom = UntangleTheme.dimens.space5,
                ),
        ) {
            UntangleLoadingDots()
        }
    }
}
