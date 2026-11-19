package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * Figma Proposal Card(섹션 `2494:62029`). 결정 전 변경 카드는 연필이 수정 시트를 연다. 반영한 카드는 [되돌리기],
 * 거절한 카드는 [다시 보기]가 있다.
 */
@Composable
internal fun ProposalCardView(
    card: MessageUiState.ProposalCard,
    onDecide: (accept: Boolean) -> Unit,
    onUndo: () -> Unit,
    onReopen: () -> Unit,
    onEdit: () -> Unit,
) {
    val source = card.before ?: card.after ?: return
    val shown = card.after ?: source
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.sm,
        contentPadding = PaddingValues(UntangleTheme.dimens.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3)) {
            Header(
                card.change,
                source,
                shown.title,
                onEdit = onEdit.takeIf { card.decision == null && card.change == ProposalChange.CHANGED },
            )
            Body(card)
            Footer(card, onDecide, onUndo, onReopen)
        }
    }
}

@Composable
private fun Header(change: ProposalChange, source: TaskUiState, title: String, onEdit: (() -> Unit)?) {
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
                .background(colors.primary.lighter, UntangleTheme.shapes.sm),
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
        if (onEdit != null) {
            Icon(
                imageVector = UntangleIcons.Pen,
                contentDescription = stringResource(R.string.chat_action_edit),
                tint = colors.label.assistive,
                modifier = Modifier
                    .size(UntangleIconSize.small)
                    .pressScaleClickable(onClick = onEdit, role = Role.Button),
            )
        }
    }
}

internal class ChangeLine(val icon: ImageVector, val label: Int, val value: String)

@Composable
private fun Body(card: MessageUiState.ProposalCard) {
    // 보관함 항목을 지우는 카드는 머리(제목·소요 시간)만 보인다.
    if (card.change == ProposalChange.DELETED && card.before?.plannedFor == null) return
    val lines = changeLines(card)
    val subtasks = card.afterSubtasks
    val showSubtasks = when (card.change) {
        ProposalChange.CREATED -> true
        ProposalChange.CHANGED -> card.beforeSubtasks != card.afterSubtasks
        ProposalChange.DELETED -> false
    }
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
            value?.let { ChangeLine(field.first, field.second, it) }
        }
    }
    val lines = fields.zip(before.values().zip(after.values())).mapNotNull { (field, pair) ->
        val (from, to) = pair
        if (from == to) null else ChangeLine(field.first, field.second, to ?: none)
    }
    if (card.beforeSubtasks == card.afterSubtasks) return lines
    val count = { list: List<SubtaskUiState> ->
        if (list.isEmpty()) none else context.getString(R.string.chat_proposal_subtask_count, list.size)
    }
    return lines + ChangeLine(UntangleIcons.Menu, R.string.chat_proposal_line_subtasks, count(card.afterSubtasks))
}

@Composable
internal fun ChangeLineRow(line: ChangeLine) {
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
        Text(
            text = line.value,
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
private fun Footer(
    card: MessageUiState.ProposalCard,
    onDecide: (Boolean) -> Unit,
    onUndo: () -> Unit,
    onReopen: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val decision = card.decision
    Row(
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (decision == null) 0.dp else 2.dp),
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
            ProposalDecision.APPLIED ->
                if (card.change == ProposalChange.DELETED) R.string.chat_proposal_deleted else R.string.chat_proposal_saved
            ProposalDecision.REJECTED -> R.string.chat_proposal_rejected
            ProposalDecision.UNDONE -> R.string.chat_proposal_undone
            ProposalDecision.FAILED -> R.string.chat_proposal_failed
        }
        val undoable = decision == ProposalDecision.APPLIED && card.canUndo
        if (undoable) {
            UndoButton(onUndo)
            Spacer(Modifier.weight(1f))
        }
        val mark = when (decision) {
            ProposalDecision.APPLIED -> Icons.Rounded.CheckCircle to SavedGreen
            ProposalDecision.REJECTED -> Icons.Rounded.Cancel to colors.label.assistive
            ProposalDecision.UNDONE, ProposalDecision.FAILED -> null
        }
        if (mark != null) {
            Icon(
                imageVector = mark.first,
                contentDescription = null,
                tint = mark.second,
                modifier = Modifier.size(UntangleIconSize.small),
            )
        }
        Text(
            text = stringResource(label),
            style = UntangleTheme.typography.caption1,
            fontWeight = FontWeight.SemiBold,
            color = colors.label.alternative,
        )
        if (!undoable) {
            Spacer(Modifier.weight(1f))
            if (decision == ProposalDecision.REJECTED) StateButton(stringResource(R.string.chat_proposal_reopen), onReopen)
        }
    }
}

// Figma `Button - Liquid Glass - Text` Small — 흰 유리 버튼을 테두리 흰 알약으로 옮긴다.
@Composable
private fun UndoButton(onClick: () -> Unit) {
    val colors = UntangleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(28.dp)
            .clip(UntangleTheme.shapes.pill)
            .background(colors.background.basic)
            .border(1.dp, colors.line.light, UntangleTheme.shapes.pill)
            .pressScaleClickable(onClick = onClick, role = Role.Button)
            .padding(horizontal = UntangleTheme.dimens.space3),
    ) {
        Text(
            text = stringResource(R.string.chat_proposal_undo),
            style = UntangleTheme.typography.caption1,
            fontWeight = FontWeight.SemiBold,
            color = colors.label.normal,
        )
    }
}

@Composable
internal fun StateButton(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = UntangleTheme.typography.body3,
        fontWeight = FontWeight.SemiBold,
        color = UntangleTheme.colors.label.normal,
        modifier = Modifier
            .clip(UntangleTheme.shapes.pill)
            .background(UntangleTheme.colors.background.darkgray)
            .pressScaleClickable(onClick = onClick, role = Role.Button)
            .padding(horizontal = UntangleTheme.dimens.space4, vertical = UntangleTheme.dimens.space2),
    )
}

@Composable
internal fun RowScope.FooterButton(text: String, background: Color, content: Color, onClick: () -> Unit) {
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

// Figma `system/green` — 디자인 시스템에 대응 토큰이 없다.
internal val SavedGreen = Color(0xFF34C759)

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
                onReopen = {},
                onEdit = {},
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
                onReopen = {},
                onEdit = {},
            )
        }
    }
}
