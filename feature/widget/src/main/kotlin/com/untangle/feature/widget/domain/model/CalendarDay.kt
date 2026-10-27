package com.untangle.feature.widget.domain.model

import java.time.LocalDate
import java.time.LocalDateTime

/** 머리 날짜와 목록이 같은 날을 가리키게 한 값으로 싣는다. */
internal data class CalendarDayTasks(val day: LocalDate, val tasks: List<WidgetTask>)

/** `feature:plan` 의 `DEFAULT_BLOCK_MINUTES` 와 같은 값이다 — 한쪽을 바꾸면 다른 쪽도 맞춘다. */
internal const val DEFAULT_BLOCK_MINUTES = 60

/**
 * `feature:plan` 의 `blockMinutes` 와 같은 계산이다 — 두 화면이 같은 할 일의 끝을 다르게 보지 않는다.
 * 0분은 높이가 없는 블록이라 상위 값과 하위 합의 0은 모두 "없음"으로 보고 다음 후보로 넘긴다.
 */
internal fun blockMinutes(estimatedMinutes: Int?, subtaskMinutesSum: Int): Int =
    estimatedMinutes?.takeIf { it > 0 }
        ?: subtaskMinutesSum.takeIf { it > 0 }
        ?: DEFAULT_BLOCK_MINUTES

/** 시작 시각이 없으면 끝도 없다 — 그 행은 하루 내내 남는다. 벽시계 시각으로 비교한다. */
internal fun WidgetTask.endOn(day: LocalDate): LocalDateTime? =
    startTime?.let { day.atTime(it).plusMinutes(blockMinutes.toLong()) }

/** 오늘 위젯의 읽기에서 샘플과 끝 시각이 지난 행을 뺀다. 순서는 읽기 그대로다. */
internal fun List<WidgetTask>.calendarDayRows(day: LocalDate, now: LocalDateTime): List<WidgetTask> =
    filter { !it.isSample && it.endOn(day)?.isAfter(now) != false }

/**
 * [calendarDayRows] 가 다음으로 바뀌는 시각 — 남은 행 가운데 가장 이른 끝 시각과 다음 자정 중 이른 쪽.
 * 시작 시각이 지나는 순간은 목록을 바꾸지 않아 계기가 아니다. [day] 가 이미 지났으면 null 이다.
 */
internal fun List<WidgetTask>.nextCalendarDayChange(day: LocalDate, now: LocalDateTime): LocalDateTime? =
    (calendarDayRows(day, now).mapNotNull { it.endOn(day) } + day.plusDays(1).atStartOfDay())
        .filter { it.isAfter(now) }
        .minOrNull()
