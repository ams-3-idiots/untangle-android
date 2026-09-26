package com.untangle.core.common.time

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class LogicalDayTest {

    private companion object {
        /** 로컬 벽시계 축이라 기본 시간대에 맡기면 CI 머신 TZ 에 따라 흔들린다. Seoul 은 DST 도 없다. */
        val ZONE: ZoneId = ZoneId.of("Asia/Seoul")
    }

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

    @Test
    fun justBeforeFourAm_belongsToThePreviousDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 3, 59, 59))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 9))
    }

    @Test
    fun exactlyFourAm_startsTheNewDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 4, 0, 0))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 10))
    }

    @Test
    fun justAfterFourAm_isTheNewDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 4, 0, 0, nano = 1_000_000))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 10))
    }

    @Test
    fun justAfterMidnight_belongsToThePreviousDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 0, 0, 0))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 9))
    }

    @Test
    fun noon_isTheSameCalendarDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 12, 0))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 10))
    }

    @Test
    fun lateEvening_isStillTheSameCalendarDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 23, 59, 59))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 10))
    }

    @Test
    fun beforeFourAm_rollsBackAcrossTheYearBoundary() {
        val today = logicalToday(clockAt(2026, 1, 1, 2, 0))
        assertThat(today).isEqualTo(LocalDate.of(2025, 12, 31))
    }

    @Test
    fun beforeFourAm_rollsBackAcrossTheMonthBoundary() {
        val today = logicalToday(clockAt(2026, 3, 1, 1, 0))
        assertThat(today).isEqualTo(LocalDate.of(2026, 2, 28))
    }

    @Test
    fun key_isExactlyTenCharIsoDate() {
        val key = logicalTodayKey(clockAt(2026, 6, 10, 12, 0))

        assertThat(key).hasLength(10)
        assertThat(Regex("""^\d{4}-\d{2}-\d{2}$""").matches(key)).isTrue()
    }

    @Test
    fun key_zeroPadsSingleDigitMonthAndDay() {
        assertThat(logicalTodayKey(clockAt(2026, 1, 5, 12, 0))).isEqualTo("2026-01-05")
    }

    @Test
    fun key_agreesWithLogicalToday_onBothSidesOfTheBoundary() {
        val before = clockAt(2026, 6, 10, 3, 59, 59)
        val after = clockAt(2026, 6, 10, 4, 0, 0)

        assertThat(logicalTodayKey(before)).isEqualTo(logicalToday(before).toString())
        assertThat(logicalTodayKey(before)).isEqualTo("2026-06-09")
        assertThat(logicalTodayKey(after)).isEqualTo(logicalToday(after).toString())
        assertThat(logicalTodayKey(after)).isEqualTo("2026-06-10")
    }

    /** `TaskDao` 의 `planned_for < :today` 비교가 이 성질에 통째로 기대고 있다. */
    @Test
    fun keys_compareLexicographicallyInDateOrder() {
        val newYearEve = logicalTodayKey(clockAt(2026, 1, 1, 2, 0))
        val newYearDay = logicalTodayKey(clockAt(2026, 1, 1, 5, 0))
        val septEnd = logicalTodayKey(clockAt(2026, 9, 30, 12, 0))
        val octStart = logicalTodayKey(clockAt(2026, 10, 1, 12, 0))

        assertThat(newYearEve < newYearDay).isTrue()
        assertThat(septEnd < octStart).isTrue()
        assertThat(newYearDay < septEnd).isTrue()
    }

    /** 다른 모듈(DAO 쿼리·피처 Repository)이 "새벽 4시"를 전제로 추론하므로 상수 값 자체가 계약이다. */
    @Test
    fun dayStartHour_isFourAm() {
        assertThat(DAY_START_HOUR).isEqualTo(4)
    }

    @Test
    fun atLogicalToday_beforeDayStartHour_landsOnNextCalendarDay() {
        val clock = clockAt(2026, 6, 10, 12, 0)

        val instant = LocalTime.of(3, 59).atLogicalToday(clock)

        assertThat(instant).isEqualTo(LocalDateTime.of(2026, 6, 11, 3, 59).atZone(ZONE).toInstant())
    }

    @Test
    fun atLogicalToday_atDayStartHour_landsOnSameCalendarDay() {
        val clock = clockAt(2026, 6, 10, 12, 0)

        val instant = LocalTime.of(4, 0).atLogicalToday(clock)

        assertThat(instant).isEqualTo(LocalDateTime.of(2026, 6, 10, 4, 0).atZone(ZONE).toInstant())
    }

    @Test
    fun atLogicalToday_whenNowIsInPreviousLogicalDay_usesThatLogicalDate() {
        val clock = clockAt(2026, 6, 10, 0, 30)

        val instant = LocalTime.of(23, 0).atLogicalToday(clock)

        assertThat(instant).isEqualTo(LocalDateTime.of(2026, 6, 9, 23, 0).atZone(ZONE).toInstant())
    }

    @Test
    fun toWallClockTime_roundTripsAtLogicalToday() {
        val clock = clockAt(2026, 6, 10, 12, 0)
        val time = LocalTime.of(9, 30)

        val instant = time.atLogicalToday(clock)

        assertThat(instant.toWallClockTime(ZONE)).isEqualTo(time)
    }
}
