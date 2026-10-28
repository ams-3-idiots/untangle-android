package com.untangle.feature.widget.domain.model

import java.time.LocalDate
import java.time.LocalDateTime

/** 머리 날짜와 목록이 같은 날을 가리키게 한 값으로 싣는다. */
internal data class CalendarDayTasks(val day: LocalDate, val tasks: List<WidgetTask>)

/** 소요시간이 없으면(0 포함) 60분으로 본다. 하위 할 일의 소요시간은 보지 않는다. */
private const val DEFAULT_DURATION_MINUTES = 60L

/** 시작 시각이 없으면 끝도 없다 — 그 행은 하루 내내 남는다. 벽시계 시각으로 비교한다. */
internal fun WidgetTask.endOn(day: LocalDate): LocalDateTime? {
    val minutes = estimatedMinutes?.takeIf { it > 0 }?.toLong() ?: DEFAULT_DURATION_MINUTES
    return startTime?.let { day.atTime(it).plusMinutes(minutes) }
}

/** 샘플과 끝 시각이 지난 행을 빼고, 시작 시각 없는 행("언제든지")을 맨 위로 올린다. 나머지 순서는 읽기 그대로다. */
internal fun List<WidgetTask>.calendarDayRows(day: LocalDate, now: LocalDateTime): List<WidgetTask> =
    filter { !it.isSample && it.endOn(day)?.isAfter(now) != false }.sortedBy { it.startTime != null }

/**
 * [calendarDayRows] 가 다음으로 바뀌는 시각 — 남은 행 가운데 가장 이른 끝 시각과 다음 자정 중 이른 쪽.
 * 시작 시각이 지나는 순간은 목록을 바꾸지 않아 계기가 아니다. [day] 가 이미 지났으면 null 이다.
 */
internal fun List<WidgetTask>.nextCalendarDayChange(day: LocalDate, now: LocalDateTime): LocalDateTime? =
    (calendarDayRows(day, now).mapNotNull { it.endOn(day) } + day.plusDays(1).atStartOfDay())
        .filter { it.isAfter(now) }
        .minOrNull()
