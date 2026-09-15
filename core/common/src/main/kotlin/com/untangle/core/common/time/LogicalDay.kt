package com.untangle.core.common.time

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 자정이 아니라 새벽 4시 — 자정을 넘겨 일하는 사용자에게 01:30은 아직 "어제"다. */
const val DAY_START_HOUR = 4

/**
 * [utcNowIsoMillis]가 UTC 스탬프인 것과 달리 이 축은 **로컬 벽시계**다 — DB `tasks`의
 * `planned_for`·`due_date`와 같은 축이라 사용자가 보는 달력 날짜와 저장 값이 어긋나지 않는다.
 */
fun logicalToday(clock: Clock = Clock.systemDefaultZone()): LocalDate {
    val now = LocalDateTime.now(clock)
    return if (now.hour < DAY_START_HOUR) now.toLocalDate().minusDays(1) else now.toLocalDate()
}

/** 폭 고정 `'YYYY-MM-DD'` — **사전순 정렬 = 날짜순 정렬**이 성립해야 `planned_for` 비교가 선다. */
fun logicalTodayKey(clock: Clock = Clock.systemDefaultZone()): String =
    logicalToday(clock).format(DateTimeFormatter.ISO_LOCAL_DATE)

/**
 * 이 벽시계 시각을 논리적 오늘 위 [Instant]로 고정한다. [DAY_START_HOUR] 앞 시각은 논리적 오늘이
 * 아니라 그 달력상 다음 날에 놓인다.
 */
fun LocalTime.atLogicalToday(clock: Clock = Clock.systemDefaultZone()): Instant {
    val today = logicalToday(clock)
    val date = if (hour < DAY_START_HOUR) today.plusDays(1) else today
    return date.atTime(this).atZone(clock.zone).toInstant()
}

/** [atLogicalToday]의 역변환. */
fun Instant.toWallClockTime(zone: ZoneId = ZoneId.systemDefault()): LocalTime =
    atZone(zone).toLocalTime()
