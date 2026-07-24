package com.untangle.core.common.time

import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 하루의 시작 시각 — 자정이 아니라 새벽 4시. 자정을 넘겨 일하는 사용자에게 01:30은 여전히
 * "어제"다. 이 경계 하나가 홈의 "오늘 배정분" 필터와 Revisit(하루 리셋) 표시 판정을 함께 지배한다.
 */
const val DAY_START_HOUR = 4

/**
 * 지금이 속한 논리적 날짜(04:00 이전이면 전날 — 경계는 LogicalDayTest가 고정).
 *
 * [utcNowIsoMillis]가 UTC 스탬프인 것과 달리 이 축은 **로컬 벽시계**다 — DB `tasks`의
 * `planned_for`·`due_date`와 같은 축이라 사용자가 보는 달력 날짜와 저장 값이 어긋나지 않는다.
 * [clock] 기본 인자는 유닛 테스트가 경계를 고정하기 위한 seam(`Clock.fixed`).
 */
fun logicalToday(clock: Clock = Clock.systemDefaultZone()): LocalDate {
    val now = LocalDateTime.now(clock)
    return if (now.hour < DAY_START_HOUR) now.toLocalDate().minusDays(1) else now.toLocalDate()
}

/**
 * [logicalToday]의 DB 저장·비교용 `'YYYY-MM-DD'` 문자열. `planned_for` 쓰기·비교에 그대로 쓴다 —
 * 폭이 고정이라 **사전순 정렬 = 날짜순 정렬**이 성립한다([utcNowIsoMillis]와 같은 이유).
 */
fun logicalTodayKey(clock: Clock = Clock.systemDefaultZone()): String =
    logicalToday(clock).format(DateTimeFormatter.ISO_LOCAL_DATE)
