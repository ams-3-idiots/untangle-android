package com.untangle.feature.todo.domain.model.todo

import com.untangle.core.common.time.DAY_START_HOUR
import com.untangle.core.common.time.logicalToday
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * 시트가 내보내는 벽시계 시각에 날짜를 붙인다. 홈은 `planned_for = 논리적 오늘`인 행만 보여 주므로
 * 배정일 = 논리적 오늘이고, 논리적 하루가 04시에 끊겨 그 앞 시각은 달력상 다음 날이다.
 */
internal fun LocalTime.toReminderInstant(clock: Clock): Instant {
    val logicalDay = logicalToday(clock)
    val date = if (hour < DAY_START_HOUR) logicalDay.plusDays(1) else logicalDay
    return date.atTime(this).atZone(clock.zone).toInstant()
}

/** 저장 경로의 거부 조건이자 칩·행의 "지남" 상태 판정 — 두 곳이 같은 규칙을 봐야 한다. */
internal fun LocalTime.isPastReminder(clock: Clock = Clock.systemDefaultZone()): Boolean =
    toReminderInstant(clock).isBefore(Instant.now(clock))

/** 저장된 인스턴트를 시트가 그리는 값으로 — 초안 비교 기준이라 커밋 경로도 이 함수를 쓴다. */
internal fun Instant.toReminderTime(): LocalTime = atZone(ZoneId.systemDefault()).toLocalTime()
