package com.untangle.core.common.time

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * [utcNowIsoMillis]가 UTC 스탬프인 것과 달리 이 축은 **로컬 벽시계**다 — DB `tasks`의
 * `planned_for`·`due_date`와 같은 축이라 사용자가 보는 달력 날짜와 저장 값이 어긋나지 않는다.
 * 하루는 기기 시간대의 달력 날짜(자정 경계)다.
 */
fun logicalToday(clock: Clock = Clock.systemDefaultZone()): LocalDate = LocalDate.now(clock)

/** 폭 고정 `'YYYY-MM-DD'` — **사전순 정렬 = 날짜순 정렬**이 성립해야 `planned_for` 비교가 선다. */
fun logicalTodayKey(clock: Clock = Clock.systemDefaultZone()): String =
    logicalToday(clock).format(DateTimeFormatter.ISO_LOCAL_DATE)

/** 이 벽시계 시각을 논리적 오늘 위 [Instant]로 고정한다. 0:00~23:59 모두 오늘 위의 시각이다. */
fun LocalTime.atLogicalToday(clock: Clock = Clock.systemDefaultZone()): Instant =
    logicalToday(clock).atTime(this).atZone(clock.zone).toInstant()

/** [atLogicalToday]의 역변환. */
fun Instant.toWallClockTime(zone: ZoneId = ZoneId.systemDefault()): LocalTime =
    atZone(zone).toLocalTime()

/**
 * 알림을 켤 때 채우는 기본 시각 — 지금의 다음 정각. 지난 시각을 실으면 켜자마자 못 쓰는 값이 된다.
 * 다음 정각이 자정을 넘기는 23시대는 오늘 위에 남도록 `23:59`이고, 23:59 그 1분 안에서는 지난 시각이다.
 */
fun defaultReminderTime(clock: Clock = Clock.systemDefaultZone()): LocalTime {
    val now = LocalTime.now(clock)
    return if (now.hour == 23) LocalTime.of(23, 59) else now.truncatedTo(ChronoUnit.HOURS).plusHours(1)
}
