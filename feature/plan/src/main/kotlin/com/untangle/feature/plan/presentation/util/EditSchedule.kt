package com.untangle.feature.plan.presentation.util

import com.untangle.core.common.time.atWallClock
import com.untangle.core.ui.component.minutesBefore
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/** 시작 시각 없이 걸린 알림(벽시계 알림)은 시작 시각과의 차이를 말할 수 없어 null이다. */
internal fun PlanTaskDetail.reminderInterval(): Int? {
    val day = plannedFor ?: return null
    val start = startTime ?: return null
    val remind = remindAt ?: return null
    return minutesBefore(day.atWallClock(start), remind)
}

/**
 * [remindBeforeMinutes]가 옮기기 전의 간격과 같으면 알림을 손대지 않은 것이라 일정을 따라 옮긴 값(초 포함)을 둔다.
 * 옮긴 뒤의 간격과 비교하면 시작 시각 없이 걸린 알림이 시작 시각을 얻는 순간 지워진다.
 * [day]가 null이면 시작 시각·알림도 비운다 — 날짜 없는 할 일에는 둘을 두지 않는다.
 */
internal fun PlanTaskDetail.withSchedule(
    day: LocalDate?,
    startTime: LocalTime?,
    remindBeforeMinutes: Int?,
): PlanTaskDetail {
    if (day == null) return copy(plannedFor = null, startTime = null, remindAt = null)
    val moved = moveTo(day, startTime)
    return if (remindBeforeMinutes == reminderInterval()) moved else moved.withReminderBefore(remindBeforeMinutes)
}

/** null이면 알림을 지운다(벽시계 알림 포함). 날짜나 시작 시각이 없으면 새 알림은 걸지 않는다. */
internal fun PlanTaskDetail.withReminderBefore(minutes: Int?): PlanTaskDetail {
    val day = plannedFor
    val start = startTime
    return when {
        minutes == null -> copy(remindAt = null)
        day == null || start == null -> this
        else -> copy(remindAt = day.atWallClock(start).minus(Duration.ofMinutes(minutes.toLong())))
    }
}

private fun PlanTaskDetail.moveTo(day: LocalDate, newStart: LocalTime?): PlanTaskDetail {
    val remind = remindAt
    val oldDay = plannedFor
    val oldStart = startTime
    val moved = when {
        remind == null -> null
        // 시작 시각을 지우면 그 시각에 매달린 알림도 사라진다. 시작 시각이 원래 없던 벽시계 알림만 남는다.
        newStart == null -> remind.takeIf { oldStart == null }
        oldDay == null || oldStart == null -> remind
        else -> remind.plus(Duration.between(oldDay.atWallClock(oldStart), day.atWallClock(newStart)))
    }
    return copy(plannedFor = day, startTime = newStart, remindAt = moved)
}
