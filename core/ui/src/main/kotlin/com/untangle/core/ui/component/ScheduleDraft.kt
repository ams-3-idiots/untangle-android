package com.untangle.core.ui.component

import com.untangle.core.common.time.atWallClock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * 수정 시트 초안의 날짜·시작 시각·알림. 알림은 [day] 위의 [startTime] − 간격이다 — 오늘 위에 놓으면 다른 날
 * 할 일의 알림이 오늘로 옮겨지거나 지난 시각이라 거부된다.
 */
data class ScheduleDraft(
    val day: LocalDate?,
    val startTime: LocalTime?,
    val remindAt: Instant?,
) {

    private val startAt: Instant?
        get() {
            val day = day ?: return null
            val start = startTime ?: return null
            return day.atWallClock(start)
        }

    /** 시작 시각 없이 걸린 알림(벽시계 알림)은 시작 시각과의 차이를 말할 수 없어 null이다. */
    fun reminderInterval(): Int? {
        val start = startAt ?: return null
        val remind = remindAt ?: return null
        return minutesBefore(start, remind)
    }

    /**
     * [remindBeforeMinutes]가 옮기기 전의 간격과 같으면 알림을 손대지 않은 것이라 일정을 따라 옮긴 값(초 포함)을 둔다.
     * 옮긴 뒤의 간격과 비교하면 시작 시각 없이 걸린 알림이 시작 시각을 얻는 순간 지워진다.
     * [day]가 null이면 시작 시각·알림도 비운다 — 날짜 없는 할 일에는 둘을 두지 않는다.
     */
    fun withSchedule(day: LocalDate?, startTime: LocalTime?, remindBeforeMinutes: Int?): ScheduleDraft {
        if (day == null) return ScheduleDraft(day = null, startTime = null, remindAt = null)
        val moved = moveTo(day, startTime)
        return if (remindBeforeMinutes == reminderInterval()) moved else moved.withReminderBefore(remindBeforeMinutes)
    }

    /** null이면 알림을 지운다(벽시계 알림 포함). 날짜나 시작 시각이 없으면 새 알림은 걸지 않는다. */
    fun withReminderBefore(minutes: Int?): ScheduleDraft {
        val start = startAt
        return when {
            minutes == null -> copy(remindAt = null)
            start == null -> this
            else -> copy(remindAt = start.minus(Duration.ofMinutes(minutes.toLong())))
        }
    }

    private fun moveTo(day: LocalDate, newStart: LocalTime?): ScheduleDraft {
        val remind = remindAt
        val oldStart = startAt
        val moved = when {
            remind == null -> null
            // 시작 시각을 지우면 그 시각에 매달린 알림도 사라진다. 시작 시각이 원래 없던 벽시계 알림만 남는다.
            newStart == null -> remind.takeIf { oldStart == null }
            oldStart == null -> remind
            else -> remind.plus(Duration.between(oldStart, day.atWallClock(newStart)))
        }
        return ScheduleDraft(day = day, startTime = newStart, remindAt = moved)
    }
}
