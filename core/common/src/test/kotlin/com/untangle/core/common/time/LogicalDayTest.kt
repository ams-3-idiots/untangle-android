package com.untangle.core.common.time

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * [logicalToday]/[logicalTodayKey] 의 **하루 경계(새벽 4시)** 고정 — issue #141.
 *
 * 이 경계 하나가 홈의 "오늘 배정분" 필터와 Revisit 판정을 함께 지배하므로, 03:59 / 04:00 양쪽을
 * [Clock.fixed] 로 못 박아 **기대 날짜를 리터럴로** 단언한다(구현의 `hour < 4` 를 테스트에서 다시
 * 계산하면 아무것도 못 잡는다).
 *
 * 시계는 항상 [ZONE] 기준으로 만든다 — 로컬 벽시계 축이라 기본 시간대에 맡기면 CI 머신 TZ 에 따라
 * 결과가 흔들린다(존이 없는 DST 지역이라 여름/겨울 편차도 없다).
 */
class LogicalDayTest {

    private companion object {
        /** 명시 고정 존. Asia/Seoul 은 DST 가 없어 벽시계 ↔ instant 변환이 1:1. */
        val ZONE: ZoneId = ZoneId.of("Asia/Seoul")
    }

    /** [ZONE] 의 주어진 벽시계 순간에 멈춘 시계 — 기기 기본 시간대와 무관하다. */
    private fun clockAt(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int = 0,
        nano: Int = 0,
    ): Clock = Clock.fixed(
        LocalDateTime.of(year, month, day, hour, minute, second, nano).atZone(ZONE).toInstant(),
        ZONE,
    )

    // ---- 1. 04:00 경계 -----------------------------------------------------

    /** 03:59:59 는 아직 "어제" — 자정을 넘겨 일하는 사용자의 새벽은 전날에 귀속된다. */
    @Test
    fun justBeforeFourAm_belongsToThePreviousDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 3, 59, 59))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 9))
    }

    /** 04:00:00 정각이 새 하루의 첫 순간(경계는 포함 쪽). */
    @Test
    fun exactlyFourAm_startsTheNewDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 4, 0, 0))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 10))
    }

    /** 04:00:00.001 — 경계 직후도 당연히 새 하루(정각 케이스의 대칭 확인). */
    @Test
    fun justAfterFourAm_isTheNewDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 4, 0, 0, nano = 1_000_000))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 10))
    }

    /** 자정 직후(00:00:00)는 달력상 날짜가 바뀌었어도 논리적으로는 전날이다. */
    @Test
    fun justAfterMidnight_belongsToThePreviousDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 0, 0, 0))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 9))
    }

    /** 정오는 달력 날짜 그대로. */
    @Test
    fun noon_isTheSameCalendarDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 12, 0))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 10))
    }

    /** 23:59:59 도 아직 같은 날 — 하루는 자정이 아니라 다음날 04:00 에 끝난다. */
    @Test
    fun lateEvening_isStillTheSameCalendarDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 23, 59, 59))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 10))
    }

    // ---- 2. minusDays(1) 롤오버 -------------------------------------------

    /** 1월 1일 새벽 02:00 → 전년도 12월 31일. 연/월이 함께 넘어가는 가장 사나운 케이스. */
    @Test
    fun beforeFourAm_rollsBackAcrossTheYearBoundary() {
        val today = logicalToday(clockAt(2026, 1, 1, 2, 0))
        assertThat(today).isEqualTo(LocalDate.of(2025, 12, 31))
    }

    /** 3월 1일 새벽 01:00 → 2월 말일(2026 은 평년이라 2월 28일). */
    @Test
    fun beforeFourAm_rollsBackAcrossTheMonthBoundary() {
        val today = logicalToday(clockAt(2026, 3, 1, 1, 0))
        assertThat(today).isEqualTo(LocalDate.of(2026, 2, 28))
    }

    // ---- 3. logicalTodayKey: 저장/비교용 문자열 형식 -----------------------

    /** DB `planned_for` 에 그대로 들어가는 값이라 폭이 고정된 `'YYYY-MM-DD'` 10자여야 한다. */
    @Test
    fun key_isExactlyTenCharIsoDate() {
        val key = logicalTodayKey(clockAt(2026, 6, 10, 12, 0))

        assertThat(key).hasLength(10)
        assertThat(Regex("""^\d{4}-\d{2}-\d{2}$""").matches(key)).isTrue()
    }

    /** 한 자리 월/일도 0 패딩된다(폭 고정이 사전순 비교의 전제). */
    @Test
    fun key_zeroPadsSingleDigitMonthAndDay() {
        assertThat(logicalTodayKey(clockAt(2026, 1, 5, 12, 0))).isEqualTo("2026-01-05")
    }

    /**
     * 두 함수는 같은 시계에서 **절대 어긋나면 안 된다** — 하나는 필터 키를, 다른 하나는 표시용
     * 날짜를 만드는데 서로 다른 날을 가리키면 "오늘 목록"과 화면 헤더가 갈라진다.
     * 경계 양쪽(03:59 / 04:00) 모두에서 확인한다.
     */
    @Test
    fun key_agreesWithLogicalToday_onBothSidesOfTheBoundary() {
        val before = clockAt(2026, 6, 10, 3, 59, 59)
        val after = clockAt(2026, 6, 10, 4, 0, 0)

        assertThat(logicalTodayKey(before)).isEqualTo(logicalToday(before).toString())
        assertThat(logicalTodayKey(before)).isEqualTo("2026-06-09")
        assertThat(logicalTodayKey(after)).isEqualTo(logicalToday(after).toString())
        assertThat(logicalTodayKey(after)).isEqualTo("2026-06-10")
    }

    /**
     * 사전순 정렬 = 날짜순 정렬 불변식. `TaskDao` 의 `planned_for < :today` 비교가 이 성질에
     * 통째로 기대고 있어서, 월/연 자리올림 지점(09-30 → 10-01, 12-31 → 01-01)까지 확인한다.
     */
    @Test
    fun keys_compareLexicographicallyInDateOrder() {
        val newYearEve = logicalTodayKey(clockAt(2026, 1, 1, 2, 0)) // -> 2025-12-31
        val newYearDay = logicalTodayKey(clockAt(2026, 1, 1, 5, 0)) // -> 2026-01-01
        val septEnd = logicalTodayKey(clockAt(2026, 9, 30, 12, 0))
        val octStart = logicalTodayKey(clockAt(2026, 10, 1, 12, 0))

        assertThat(newYearEve < newYearDay).isTrue()
        assertThat(septEnd < octStart).isTrue()
        assertThat(newYearDay < septEnd).isTrue()
    }

    // ---- 4. 경계 상수 자체 -------------------------------------------------

    /**
     * 다른 모듈(DAO 쿼리 주석·피처 Repository)이 "새벽 4시"를 전제로 추론하므로, 상수 값 자체가
     * 계약이다. 값이 바뀌면 하루의 정의가 바뀌는 것이라 여기서 먼저 실패해야 한다.
     */
    @Test
    fun dayStartHour_isFourAm() {
        assertThat(DAY_START_HOUR).isEqualTo(4)
    }
}
