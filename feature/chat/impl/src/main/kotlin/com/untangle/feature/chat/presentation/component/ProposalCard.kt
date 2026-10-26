package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.clockLabel
import com.untangle.core.ui.component.estimateLabel
import com.untangle.feature.chat.R
import com.untangle.feature.chat.domain.model.ProposalChange
import com.untangle.feature.chat.domain.model.toPlannedDateOrNull
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.ProposalDecision
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import com.untangle.feature.chat.presentation.util.plannedDateLabel
import com.untangle.feature.chat.presentation.util.plannedDateLine
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Figma Proposal Card(섹션 `2494:62029`). 결정한 카드의 모습은 Figma에 없어 바닥에 결과 한 줄만 남기고,
 * 반영하지 않은 카드(거절·되돌림·실패)는 흐리게 그린다. [되돌리기]는 반영한 추가·삭제 카드에만 있다.
 */
@Composable
internal fun ProposalCardView(
    card: MessageUiState.ProposalCard,
    onDecide: (accept: Boolean) -> Unit,
    onUndo: () -> Unit,
) {
    val source = card.before ?: card.after ?: return
    val shown = card.after ?: source
    val dimmed = card.decision != null && card.decision != ProposalDecision.APPLIED
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.sm,
        contentPadding = PaddingValues(UntangleTheme.dimens.space4),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
            modifier = if (dimmed) Modifier.alpha(DimmedAlpha) else Modifier,
        ) {
            Header(card.change, source, shown.title)
            Body(card)
            Footer(card, onDecide, onUndo)
        }
    }
}

@Composable
private fun Header(change: ProposalChange, source: TaskUiState, title: String) {
    val colors = UntangleTheme.colors
    val today = remember { LocalDate.now() }
    val context = LocalContext.current
    // 부제는 원래 항목이 놓인 자리다 — 새로 만드는 카드에는 없다.
    val subtitle = if (change == ProposalChange.CREATED) {
        null
    } else if (source.plannedFor != null) {
        context.plannedDateLine(source.plannedFor, null, null, today)?.first
    } else {
        source.estimatedMinutes?.takeIf { it > 0 }?.let { estimateLabel(it) }
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(colors.primary.lighter, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (source.plannedFor != null) UntangleIcons.Calendar else UntangleIcons.Checkboard,
                contentDescription = null,
                tint = colors.primary.normal,
                modifier = Modifier.size(UntangleIconSize.small),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = UntangleTheme.typography.body1,
                fontWeight = FontWeight.SemiBold,
                color = colors.label.normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(text = subtitle, style = UntangleTheme.typography.caption1, color = colors.label.alternative)
            }
        }
        ChangeBadge(change)
    }
}

@Composable
private fun ChangeBadge(change: ProposalChange) {
    val colors = UntangleTheme.colors
    val (label, background, content) = when (change) {
        ProposalChange.CREATED -> Triple(R.string.chat_proposal_add, colors.primary.lighter, colors.primary.dark)
        ProposalChange.CHANGED -> Triple(R.string.chat_proposal_change, colors.background.darkgray, colors.label.alternative)
        ProposalChange.DELETED -> Triple(R.string.chat_proposal_delete, colors.redVivid.copy(alpha = 0.12f), colors.redVivid)
    }
    Text(
        text = stringResource(label),
        style = UntangleTheme.typography.caption2,
        fontWeight = FontWeight.SemiBold,
        color = content,
        modifier = Modifier
            .clip(UntangleTheme.shapes.pill)
            .background(background)
            .padding(horizontal = 9.dp, vertical = UntangleTheme.dimens.space1),
    )
}

private class ChangeLine(val icon: ImageVector, val label: Int, val from: String?, val to: String)

@Composable
private fun Body(card: MessageUiState.ProposalCard) {
    val lines = changeLines(card)
    val subtasks = if (card.change == ProposalChange.DELETED) card.beforeSubtasks else card.afterSubtasks
    val showSubtasks = card.change != ProposalChange.CHANGED || card.beforeSubtasks != card.afterSubtasks
    if (lines.isEmpty() && (subtasks.isEmpty() || !showSubtasks)) return
    Column {
        lines.forEach { ChangeLineRow(it) }
        if (showSubtasks && subtasks.isNotEmpty()) {
            Column(modifier = Modifier.padding(top = UntangleTheme.dimens.space1)) {
                subtasks.forEachIndexed { index, subtask -> NumberedSubtask(index + 1, subtask) }
            }
        }
    }
}

@Composable
private fun changeLines(card: MessageUiState.ProposalCard): List<ChangeLine> {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }
    val none = stringResource(R.string.chat_card_edit_date_none)

    @Composable
    fun TaskUiState.values(): List<String?> {
        val dateLine = context.plannedDateLine(plannedFor, plannedTime, estimatedMinutes, today)
        return listOf(
            title,
            dateLine?.first,
            dateLine?.second,
            remindAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
                ?.atZone(ZoneId.systemDefault())
                ?.let { at ->
                    val time = clockLabel(at.toLocalTime())
                    // 할 일과 다른 날의 알림은 날짜를 붙인다 — 시각만 비교하면 날짜만 바뀐 알림이 변경 줄에서 빠진다.
                    if (at.toLocalDate() == plannedFor.toPlannedDateOrNull()) {
                        time
                    } else {
                        stringResource(R.string.chat_proposal_alarm_dated, context.plannedDateLabel(at.toLocalDate(), today), time)
                    }
                },
            // 시각이 있으면 시간 칸이 끝 시각까지 보인다.
            estimatedMinutes?.takeIf { it > 0 && dateLine?.second == null }?.let { estimateLabel(it) },
        )
    }
    val fields = listOf(
        UntangleIcons.Memo to R.string.chat_proposal_line_title,
        UntangleIcons.Calendar to R.string.chat_proposal_line_date,
        UntangleIcons.Time to R.string.chat_proposal_line_time,
        UntangleIcons.Alarm to R.string.chat_proposal_line_alarm,
        UntangleIcons.Time to R.string.chat_proposal_line_estimate,
    )
    val before = card.before
    val after = card.after
    if (before == null || after == null) {
        val values = (after ?: before)?.values().orEmpty()
        // 새로 만들거나 지우는 카드는 제목이 머리에 있다.
        return fields.zip(values).drop(1).mapNotNull { (field, value) ->
            value?.let { ChangeLine(field.first, field.second, null, it) }
        }
    }
    val lines = fields.zip(before.values().zip(after.values())).mapNotNull { (field, pair) ->
        val (from, to) = pair
        if (from == to) null else ChangeLine(field.first, field.second, from ?: none, to ?: none)
    }
    if (card.beforeSubtasks == card.afterSubtasks) return lines
    val count = { list: List<SubtaskUiState> ->
        if (list.isEmpty()) none else context.getString(R.string.chat_proposal_subtask_count, list.size)
    }
    return lines + ChangeLine(
        UntangleIcons.Menu,
        R.string.chat_proposal_line_subtasks,
        count(card.beforeSubtasks),
        count(card.afterSubtasks),
    )
}

@Composable
private fun ChangeLineRow(line: ChangeLine) {
    val colors = UntangleTheme.colors
    val style = UntangleTheme.typography.body3
    Row(
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Icon(
            imageVector = line.icon,
            contentDescription = null,
            tint = colors.label.alternative,
            modifier = Modifier.size(UntangleIconSize.small),
        )
        Text(
            text = stringResource(line.label),
            style = style,
            color = colors.label.alternative,
            modifier = Modifier.widthIn(min = 52.dp),
        )
        if (line.from != null) {
            Text(text = line.from, style = style, color = colors.label.assistive)
            Icon(
                imageVector = UntangleIcons.ArrowRight,
                contentDescription = null,
                tint = colors.label.assistive,
                modifier = Modifier.size(UntangleIconSize.small),
            )
        }
        Text(
            text = line.to,
            style = style,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary.normal,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun NumberedSubtask(number: Int, subtask: SubtaskUiState) {
    val colors = UntangleTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
    ) {
        Box(
            modifier = Modifier
                .size(UntangleTheme.dimens.space6)
                .background(colors.primary.lighter, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = number.toString(), style = UntangleTheme.typography.caption2, color = colors.primary.dark)
        }
        Text(
            text = subtask.title,
            style = UntangleTheme.typography.body1,
            color = colors.label.normal,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun Footer(card: MessageUiState.ProposalCard, onDecide: (Boolean) -> Unit, onUndo: () -> Unit) {
    val colors = UntangleTheme.colors
    val decision = card.decision
    Row(
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (decision == null) {
            FooterButton(stringResource(R.string.chat_proposal_reject), colors.background.darkgray, colors.label.normal) {
                onDecide(false)
            }
            if (card.change == ProposalChange.DELETED) {
                FooterButton(stringResource(R.string.chat_proposal_delete), colors.redVivid, colors.staticWhite) {
                    onDecide(true)
                }
            } else {
                FooterButton(stringResource(R.string.chat_proposal_accept), colors.primary.normal, colors.staticWhite) {
                    onDecide(true)
                }
            }
            return@Row
        }
        val label = when (decision) {
            ProposalDecision.APPLIED -> when (card.change) {
                ProposalChange.CREATED -> R.string.chat_proposal_saved
                ProposalChange.CHANGED -> R.string.chat_proposal_changed
                ProposalChange.DELETED -> R.string.chat_proposal_deleted
            }
            ProposalDecision.REJECTED -> R.string.chat_proposal_rejected
            ProposalDecision.UNDONE -> R.string.chat_proposal_undone
            ProposalDecision.FAILED -> R.string.chat_proposal_failed
        }
        if (decision == ProposalDecision.APPLIED) {
            Icon(
                imageVector = UntangleIcons.Check,
                contentDescription = null,
                tint = colors.primary.normal,
                modifier = Modifier.size(UntangleIconSize.small),
            )
        }
        Text(
            text = stringResource(label),
            style = UntangleTheme.typography.caption1,
            fontWeight = FontWeight.SemiBold,
            color = colors.label.alternative,
        )
        Spacer(Modifier.weight(1f))
        if (decision == ProposalDecision.APPLIED && card.change != ProposalChange.CHANGED) {
            Text(
                text = stringResource(R.string.chat_proposal_undo),
                style = UntangleTheme.typography.body3,
                fontWeight = FontWeight.SemiBold,
                color = colors.label.normal,
                modifier = Modifier
                    .clip(UntangleTheme.shapes.pill)
                    .background(colors.background.darkgray)
                    .pressScaleClickable(onClick = onUndo, role = Role.Button)
                    .padding(horizontal = UntangleTheme.dimens.space4, vertical = UntangleTheme.dimens.space2),
            )
        }
    }
}

@Composable
private fun RowScope.FooterButton(text: String, background: Color, content: Color, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .weight(1f)
            .clip(UntangleTheme.shapes.pill)
            .background(background)
            .pressScaleClickable(onClick = onClick, role = Role.Button)
            .padding(vertical = UntangleTheme.dimens.space2),
    ) {
        Text(text = text, style = UntangleTheme.typography.body3, fontWeight = FontWeight.SemiBold, color = content)
    }
}

private const val DimmedAlpha = 0.5f

@Preview(showBackground = true, widthDp = 320)
@Composable
private fun ProposalCardPreview() {
    val todo = TaskUiState("t1", "보고서 초안 마무리하기", estimatedMinutes = 60)
    UntangleTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            ProposalCardView(
                MessageUiState.ProposalCard(
                    id = "proposal#1",
                    proposalId = "1",
                    proposalType = "update_todo",
                    before = todo,
                    after = todo.copy(estimatedMinutes = 120),
                    afterSubtasks = listOf(SubtaskUiState("s1", "자료 모으기"), SubtaskUiState("s2", "목차 잡기")),
                ),
                onDecide = {},
                onUndo = {},
            )
            ProposalCardView(
                MessageUiState.ProposalCard(
                    id = "proposal#2",
                    proposalId = "2",
                    proposalType = "create_plan",
                    after = TaskUiState("p1", "주간 팀 회의", estimatedMinutes = 60, plannedFor = "2026-10-24", plannedTime = "14:00"),
                    decision = ProposalDecision.APPLIED,
                ),
                onDecide = {},
                onUndo = {},
            )
        }
    }
}
