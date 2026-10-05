package com.untangle.core.common.time

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val PLANNED_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

/**
 * [utcNowIsoMillis]가 UTC 스탬프인 것과 달리 이 축은 **로컬 벽시계**다 — DB `tasks`의
 * `planned_for`·`due_date`와 같은 축이라 사용자가 보는 달력 날짜와 저장 값이 어긋나지 않는다.
 */
fun logicalToday(clock: Clock = Clock.systemDefaultZone()): LocalDate = LocalDate.now(clock)

/** 폭 고정 `'YYYY-MM-DD'` — **사전순 정렬 = 날짜순 정렬**이 성립해야 `planned_for` 비교가 선다. */
fun logicalTodayKey(clock: Clock = Clock.systemDefaultZone()): String =
    logicalToday(clock).format(DateTimeFormatter.ISO_LOCAL_DATE)

/** `tasks.planned_time`의 `HH:mm` — 서버가 초가 붙은 값을 422로 거절하므로 초 이하는 버린다. */
fun LocalTime.toPlannedTimeKey(): String = format(PLANNED_TIME_FORMAT)

/** 0시부터 23시 59분까지 모두 이 날짜 위의 시각이다 — 새벽도 다음 날로 넘기지 않는다. */
fun LocalDate.atWallClock(time: LocalTime, zone: ZoneId = ZoneId.systemDefault()): Instant =
    atTime(time).atZone(zone).toInstant()

fun LocalTime.atLogicalToday(clock: Clock = Clock.systemDefaultZone()): Instant =
    logicalToday(clock).atWallClock(this, clock.zone)

/** [atLogicalToday]의 역변환. */
fun Instant.toWallClockTime(zone: ZoneId = ZoneId.systemDefault()): LocalTime =
    atZone(zone).toLocalTime()

/** 23:59 그 1분 안에서는 지난 시각이라 저장이 거부된다. */
fun defaultReminderTime(clock: Clock = Clock.systemDefaultZone()): LocalTime {
    val now = LocalTime.now(clock)
    return if (now.hour == 23) LocalTime.of(23, 59) else now.truncatedTo(ChronoUnit.HOURS).plusHours(1)
}
