package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.DayNumber
import com.untangle.core.ui.component.labelRes
import com.untangle.feature.plan.R
import com.untangle.feature.plan.presentation.contract.PlanContract
import java.time.LocalDate

// 팔레트에 대응하는 시맨틱 슬롯이 없는 Figma 값(Gray500)이다.
private val WeekdayLabelColor = Color(0xFF8C8CA0)

private val WeekdayToCircleGap = 6.dp
private val DotSize = 4.dp
private val DotTopInCircle = 30.5.dp

@Composable
internal fun WeekStrip(
    days: List<PlanContract.WeekDay>,
    onSelectDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth().padding(horizontal = UntangleTheme.dimens.space6)) {
        for (day in days) {
            WeekCell(
                day = day,
                onClick = { onSelectDay(day.date) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun WeekCell(
    day: PlanContract.WeekDay,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val weekday = stringResource(day.date.dayOfWeek.labelRes())
    val description = stringResource(R.string.plan_week_cd_day, day.date.monthValue, day.date.dayOfMonth, weekday)
    val state = listOfNotNull(
        stringResource(R.string.plan_day_today).takeIf { day.isToday },
        stringResource(R.string.plan_week_cd_has_tasks).takeIf { day.hasDot },
    ).joinToString(", ")

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .pressScaleClickable(onClick = onClick)
            // 요일·숫자·점이 따로 읽히지 않게 칸 하나를 한 번에 읽는다.
            .clearAndSetSemantics {
                contentDescription = description
                stateDescription = state
                selected = day.isSelected
            },
    ) {
        Text(
            text = weekday,
            style = UntangleTheme.typography.caption1,
            color = WeekdayLabelColor,
        )
        Spacer(modifier = Modifier.height(WeekdayToCircleGap))
        DayNumber(
            day = day.date.dayOfMonth,
            selected = day.isSelected,
            isToday = day.isToday,
            isPast = day.isPast,
        ) {
            if (day.hasDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = DotTopInCircle)
                        .size(DotSize)
                        .background(colors.label.alternative, CircleShape),
                )
            }
        }
    }
}

private val PreviewToday: LocalDate = LocalDate.of(2026, 10, 1)

@Composable
private fun WeekStripPreviewFrame(selectedDay: LocalDate) {
    val state = PlanContract.State(
        today = PreviewToday,
        selectedDay = selectedDay,
        datesWithTasks = setOf(PreviewToday.minusDays(2), PreviewToday, PreviewToday.plusDays(2)),
    )
    UntangleTheme {
        WeekStrip(days = state.weekDays, onSelectDay = {})
    }
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun WeekStripTodaySelectedPreview() {
    WeekStripPreviewFrame(selectedDay = PreviewToday)
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun WeekStripOtherDaySelectedPreview() {
    WeekStripPreviewFrame(selectedDay = PreviewToday.plusDays(2))
}
