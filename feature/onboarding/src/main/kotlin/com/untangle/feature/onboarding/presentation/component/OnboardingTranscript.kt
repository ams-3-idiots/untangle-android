package com.untangle.feature.onboarding.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.asString
import com.untangle.feature.onboarding.R
import com.untangle.feature.onboarding.presentation.contract.OnboardingContract
import com.untangle.feature.onboarding.presentation.contract.state.MessageUiState
import com.untangle.feature.onboarding.presentation.contract.state.ReportTargetUiState

// 10.dp = `shapes.sm`의 per-corner 적용 — 테마에 비대칭 shape 토큰 슬롯이 없다.
private val AiBubbleShape: Shape =
    RoundedCornerShape(topStart = 0.dp, topEnd = 10.dp, bottomEnd = 10.dp, bottomStart = 10.dp)
private val UserBubbleShape: Shape =
    RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomEnd = 0.dp, bottomStart = 10.dp)

private val BubbleMaxWidth = 267.dp

/** [turnId]가 non-null인 카드에만 👍/신고 행이 붙는다 — 고정 문구는 AI 답변이 아니다. */
@Composable
internal fun OnboardingMessageItem(
    message: MessageUiState,
    previous: MessageUiState?,
    turnId: String?,
    state: OnboardingContract.State,
    onIntent: (OnboardingContract.Intent) -> Unit,
) {
    when (message) {
        is MessageUiState.Ai -> AiRow(showAvatar = previous !is MessageUiState.Ai) {
            AiBubble(message.text.asString())
        }
        is MessageUiState.User -> UserMessage(message.text)
        MessageUiState.Typing -> TypingIndicator()
        MessageUiState.HomeCta -> HomeCtaButton(onClick = { onIntent(OnboardingContract.Intent.GoHome) })
        is MessageUiState.DumpCard -> CardTurn(turnId, message, state, onIntent) {
            DumpCardView(
                card = message,
                onToggle = { taskId -> onIntent(OnboardingContract.Intent.ToggleDumpItem(message.id, taskId)) },
                onSave = { onIntent(OnboardingContract.Intent.SaveDumpCard(message.id)) },
            )
        }
        is MessageUiState.SplitCard -> CardTurn(turnId, message, state, onIntent) {
            SplitCardView(
                card = message,
                onSave = { onIntent(OnboardingContract.Intent.SaveSplitCard(message.id)) },
            )
        }
    }
}

@Composable
private fun CardTurn(
    turnId: String?,
    message: MessageUiState,
    state: OnboardingContract.State,
    onIntent: (OnboardingContract.Intent) -> Unit,
    card: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
        AiAttachmentRow { Box(modifier = Modifier.widthIn(max = BubbleMaxWidth)) { card() } }
        if (turnId != null) FeedbackRow(id = turnId, target = message, state = state, onIntent = onIntent)
    }
}

@Composable
private fun AiRow(showAvatar: Boolean, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // 아바타를 뺄 때도 자리는 남긴다 — 묶인 버블의 좌측 정렬이 첫 버블과 어긋나면 안 된다.
        if (showAvatar) {
            TangleFace(eyesUp = false, modifier = Modifier.clip(CircleShape), size = 40.dp)
        } else {
            Box(Modifier.size(40.dp))
        }
        content()
    }
}

@Composable
internal fun AiAttachmentRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 아바타 40dp + spacing 8dp = AI 버블과 같은 들여쓰기(아바타 폭이 바뀌면 동반 수정).
        Box(Modifier.size(40.dp))
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun AiBubble(text: String) {
    val colors = UntangleTheme.colors
    Box(
        modifier = Modifier
            .widthIn(max = BubbleMaxWidth)
            .clip(AiBubbleShape)
            .background(colors.background.basic)
            .padding(12.dp),
    ) {
        Text(text = text, style = UntangleTheme.typography.body4, color = colors.label.neutral)
    }
}

// bold는 완료 마커지 disabled가 아니다 — 재신고 탭은 계속 시트를 열고 a11y 라벨만 바뀐다.
@Composable
private fun FeedbackRow(
    id: String,
    target: MessageUiState,
    state: OnboardingContract.State,
    onIntent: (OnboardingContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val thumbedUp = id in state.thumbsUpIds
    val reported = id in state.reportedIds
    AiAttachmentRow {
        Row(horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
            Icon(
                imageVector = if (thumbedUp) UntangleIcons.ThumbsUpBold else UntangleIcons.ThumbsUp,
                contentDescription = stringResource(R.string.onboarding_feedback_cd_thumbs_up),
                tint = if (thumbedUp) colors.label.strong else colors.label.assistive,
                modifier = Modifier
                    .size(16.dp)
                    .pressScaleClickable(onClick = { onIntent(OnboardingContract.Intent.ThumbsUp(ReportTargetUiState(id, target))) }),
            )
            Icon(
                imageVector = if (reported) UntangleIcons.ThumbsDownBold else UntangleIcons.ThumbsDown,
                contentDescription = if (reported) {
                    stringResource(R.string.onboarding_feedback_cd_reported)
                } else {
                    stringResource(R.string.onboarding_report_sheet_title)
                },
                tint = if (reported) colors.label.strong else colors.label.assistive,
                modifier = Modifier
                    .size(16.dp)
                    .pressScaleClickable(
                        onClick = {
                            onIntent(OnboardingContract.Intent.ReportMessage(ReportTargetUiState(turnId = id, message = target)))
                        },
                    ),
            )
        }
    }
}

@Composable
private fun UserMessage(text: String) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = BubbleMaxWidth)
                .clip(UserBubbleShape)
                .background(colors.primary.normal)
                .padding(12.dp),
        ) {
            Text(text = text, style = UntangleTheme.typography.body4, color = colors.staticWhite)
        }
    }
}

@Composable
private fun TypingIndicator() {
    val colors = UntangleTheme.colors
    AiRow(showAvatar = true) {
        Box(
            modifier = Modifier
                .clip(AiBubbleShape)
                .background(colors.background.basic)
                .padding(horizontal = 14.dp, vertical = 16.dp),
        ) {
            UntangleLoadingDots()
        }
    }
}
