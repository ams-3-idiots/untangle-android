package com.untangle.feature.todo.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.untangle.core.ui.component.clockHour12
import com.untangle.core.ui.component.isAfternoon
import com.untangle.feature.todo.R
import java.time.LocalDate
import java.time.LocalTime

/** 알림 시각 표기의 정본 — 소비처는 이 함수를 부를 뿐 자체 포맷을 두지 않는다. */
@Composable
internal fun reminderLabel(time: LocalTime): String = stringResource(
    if (isAfternoon(time)) R.string.todo_reminder_time_pm else R.string.todo_reminder_time_am,
    clockHour12(time),
    time.minute,
)

@Composable
internal fun dayLabel(day: LocalDate?, today: LocalDate): String = when (day) {
    null -> stringResource(R.string.todo_edit_day_none)
    today.minusDays(1) -> stringResource(R.string.todo_edit_day_yesterday)
    today -> stringResource(R.string.todo_edit_day_today)
    today.plusDays(1) -> stringResource(R.string.todo_edit_day_tomorrow)
    else -> stringResource(R.string.todo_edit_day_month_day, day.monthValue, day.dayOfMonth)
}
