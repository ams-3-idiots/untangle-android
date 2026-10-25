package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.clockLabel
import com.untangle.core.ui.component.clockRangeLabel
import com.untangle.core.ui.component.estimateLabel
import com.untangle.core.ui.component.labelRes
import com.untangle.feature.chat.R
import com.untangle.feature.chat.domain.model.toPlannedDateOrNull
import com.untangle.feature.chat.domain.model.toPlannedTimeOrNull
import com.untangle.feature.chat.presentation.contract.state.BriefingUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState

/** Figma Briefing Card `2494:62054` — 정보 카드라 버튼도 탭도 없다. */
@Composable
internal fun BriefingCard(briefing: BriefingUiState, modifier: Modifier = Modifier) {
    val colors = UntangleTheme.colors
    UntangleCard(
        modifier = modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.sm,
        contentPadding = PaddingValues(UntangleTheme.dimens.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BriefingHeader(briefing)
            if (briefing.plans.isNotEmpty()) {
                Column {
                    SectionLabel(UntangleIcons.Calendar, stringResource(R.string.chat_briefing_plans))
                    briefing.plans.forEach { PlanRow(it) }
                }
            }
            if (briefing.plans.isNotEmpty() && briefing.todos.isNotEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(UntangleTheme.dimens.hairline)
                        .background(colors.line.light),
                )
            }
            if (briefing.todos.isNotEmpty()) {
                Column {
                    SectionLabel(UntangleIcons.Checkboard, stringResource(R.string.chat_briefing_todos))
                    briefing.todos.forEach { TodoRow(it) }
                }
            }
        }
    }
}

@Composable
private fun BriefingHeader(briefing: BriefingUiState) {
    val colors = UntangleTheme.colors
    val date = briefing.date.toPlannedDateOrNull()?.let {
        stringResource(R.string.chat_briefing_date, it.monthValue, it.dayOfMonth, stringResource(it.dayOfWeek.labelRes()))
    }
    val counts = stringResource(R.string.chat_briefing_counts, briefing.planCount, briefing.todoCount)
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
                imageVector = UntangleIcons.Star,
                contentDescription = null,
                tint = colors.primary.normal,
                modifier = Modifier.size(UntangleIconSize.small),
            )
        }
        Column {
            Text(
                text = stringResource(R.string.chat_briefing_title),
                style = UntangleTheme.typography.body1,
                color = colors.label.normal,
            )
            Text(
                text = listOfNotNull(date, counts).joinToString(" · "),
                style = UntangleTheme.typography.caption1,
                color = colors.label.alternative,
            )
        }
    }
}

@Composable
private fun SectionLabel(icon: ImageVector, text: String) {
    val color = UntangleTheme.colors.label.alternative
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = UntangleTheme.dimens.space1, bottom = 2.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(UntangleIconSize.small))
        Text(text = text, style = UntangleTheme.typography.caption1, color = color)
    }
}

@Composable
private fun PlanRow(plan: TaskUiState) {
    val colors = UntangleTheme.colors
    val context = LocalContext.current
    val start = plan.plannedTime.toPlannedTimeOrNull()
    val end = start?.let { s -> plan.estimatedMinutes?.takeIf { it > 0 }?.let { s.plusMinutes(it.toLong()) } }
    val estimate = plan.estimatedMinutes?.takeIf { it > 0 }?.let { estimateLabel(it) }
    // 시작 시각은 왼쪽 열이 이미 보인다 — 끝을 모르면 meta에 다시 적지 않는다.
    val meta = when {
        start == null -> estimate
        end == null -> null
        else -> "${context.clockRangeLabel(start, end)} · $estimate"
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = UntangleTheme.dimens.space2),
    ) {
        Text(
            text = start?.let { clockLabel(it) } ?: stringResource(R.string.chat_briefing_time_undecided),
            style = UntangleTheme.typography.caption1,
            color = colors.primary.strong,
            modifier = Modifier.width(PlanTimeWidth),
        )
        Box(
            Modifier
                .size(width = 3.dp, height = 30.dp)
                .background(colors.primary.normal, RoundedCornerShape(2.dp)),
        )
        RowTexts(plan.title, meta, Modifier.weight(1f))
    }
}

@Composable
private fun TodoRow(todo: TaskUiState) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Box(
            Modifier
                .size(22.dp)
                .border(1.5.dp, UntangleTheme.colors.line.normal, CircleShape),
        )
        RowTexts(todo.title, todo.estimatedMinutes?.takeIf { it > 0 }?.let { estimateLabel(it) }, Modifier.weight(1f))
    }
}

@Composable
private fun RowTexts(title: String, meta: String?, modifier: Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(text = title, style = UntangleTheme.typography.body1, color = UntangleTheme.colors.label.normal)
        if (meta != null) {
            Text(text = meta, style = UntangleTheme.typography.caption1, color = UntangleTheme.colors.label.alternative)
        }
    }
}

private val PlanTimeWidth = 76.dp

@Preview(showBackground = true)
@Composable
private fun BriefingCardPreview() {
    UntangleTheme {
        BriefingCard(
            BriefingUiState(
                date = "2026-10-23",
                plans = listOf(
                    TaskUiState("p0", "약 먹기", plannedFor = "2026-10-23"),
                    TaskUiState("p1", "보고서 초안 마무리하기", estimatedMinutes = 60, plannedFor = "2026-10-23", plannedTime = "10:00"),
                    TaskUiState("p2", "팀 회의", plannedFor = "2026-10-23", plannedTime = "14:00"),
                ),
                todos = listOf(TaskUiState("t1", "이메일 답장하기", estimatedMinutes = 15), TaskUiState("t2", "장보기")),
                planCount = 3,
                todoCount = 2,
            ),
            modifier = Modifier.padding(16.dp),
        )
    }
}
