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
    fun justBeforeMidnight_belongsToTheSameDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 23, 59, 59))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 10))
    }

    @Test
    fun exactlyMidnight_startsTheNewDay() {
        val today = logicalToday(clockAt(2026, 6, 11, 0, 0, 0))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 11))
    }

    @Test
    fun smallHours_belongToTheirOwnCalendarDay() {
        assertThat(logicalToday(clockAt(2026, 6, 10, 3, 59, 59))).isEqualTo(LocalDate.of(2026, 6, 10))
        assertThat(logicalToday(clockAt(2026, 6, 10, 4, 0, 0))).isEqualTo(LocalDate.of(2026, 6, 10))
    }

    @Test
    fun noon_isTheSameCalendarDay() {
        val today = logicalToday(clockAt(2026, 6, 10, 12, 0))
        assertThat(today).isEqualTo(LocalDate.of(2026, 6, 10))
    }

    @Test
    fun midnight_advancesAcrossTheYearBoundary() {
        val today = logicalToday(clockAt(2026, 1, 1, 0, 0))
        assertThat(today).isEqualTo(LocalDate.of(2026, 1, 1))
    }

    @Test
    fun midnight_advancesAcrossTheMonthBoundary() {
        val today = logicalToday(clockAt(2026, 3, 1, 0, 0))
        assertThat(today).isEqualTo(LocalDate.of(2026, 3, 1))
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
        val before = clockAt(2026, 6, 10, 23, 59, 59)
        val after = clockAt(2026, 6, 11, 0, 0, 0)

        assertThat(logicalTodayKey(before)).isEqualTo(logicalToday(before).toString())
        assertThat(logicalTodayKey(before)).isEqualTo("2026-06-10")
        assertThat(logicalTodayKey(after)).isEqualTo(logicalToday(after).toString())
        assertThat(logicalTodayKey(after)).isEqualTo("2026-06-11")
    }

    /** `TaskDao` 의 `planned_for < :today` 비교가 이 성질에 통째로 기대고 있다. */
    @Test
    fun keys_compareLexicographicallyInDateOrder() {
        val newYearEve = logicalTodayKey(clockAt(2025, 12, 31, 23, 59))
        val newYearDay = logicalTodayKey(clockAt(2026, 1, 1, 0, 0))
        val septEnd = logicalTodayKey(clockAt(2026, 9, 30, 12, 0))
        val octStart = logicalTodayKey(clockAt(2026, 10, 1, 12, 0))

        assertThat(newYearEve < newYearDay).isTrue()
        assertThat(septEnd < octStart).isTrue()
        assertThat(newYearDay < septEnd).isTrue()
    }

    @Test
    fun toPlannedTimeKey_keepsOnlyHoursAndMinutes() {
        assertThat(LocalTime.of(9, 5, 59, 123_000_000).toPlannedTimeKey()).isEqualTo("09:05")
        assertThat(LocalTime.MIDNIGHT.toPlannedTimeKey()).isEqualTo("00:00")
    }

    @Test
    fun atLogicalToday_smallHours_landOnTodayNotTomorrow() {
        val clock = clockAt(2026, 6, 10, 12, 0)

        assertThat(LocalTime.of(0, 0).atLogicalToday(clock))
            .isEqualTo(LocalDateTime.of(2026, 6, 10, 0, 0).atZone(ZONE).toInstant())
        assertThat(LocalTime.of(3, 59).atLogicalToday(clock))
            .isEqualTo(LocalDateTime.of(2026, 6, 10, 3, 59).atZone(ZONE).toInstant())
    }

    @Test
    fun atLogicalToday_lastMinute_landsOnToday() {
        val clock = clockAt(2026, 6, 10, 12, 0)

        val instant = LocalTime.of(23, 59).atLogicalToday(clock)

        assertThat(instant).isEqualTo(LocalDateTime.of(2026, 6, 10, 23, 59).atZone(ZONE).toInstant())
    }

    @Test
    fun atLogicalToday_inTheSmallHours_usesThatCalendarDate() {
        val clock = clockAt(2026, 6, 10, 2, 0)

        val instant = LocalTime.of(9, 0).atLogicalToday(clock)

        assertThat(instant).isEqualTo(LocalDateTime.of(2026, 6, 10, 9, 0).atZone(ZONE).toInstant())
    }

    @Test
    fun atWallClock_afternoonAndSmallHours_bothLandOnThatDate() {
        val date = LocalDate.of(2030, 1, 2)

        assertThat(date.atWallClock(LocalTime.of(15, 0), ZONE))
            .isEqualTo(LocalDateTime.of(2030, 1, 2, 15, 0).atZone(ZONE).toInstant())
        assertThat(date.atWallClock(LocalTime.of(2, 0), ZONE))
            .isEqualTo(LocalDateTime.of(2030, 1, 2, 2, 0).atZone(ZONE).toInstant())
    }

    @Test
    fun toWallClockTime_roundTripsAtLogicalToday() {
        val clock = clockAt(2026, 6, 10, 12, 0)
        val time = LocalTime.of(9, 30)

        val instant = time.atLogicalToday(clock)

        assertThat(instant.toWallClockTime(ZONE)).isEqualTo(time)
    }

    @Test
    fun defaultReminderTime_isTheNextWholeHour() {
        assertThat(defaultReminderTime(clockAt(2026, 6, 10, 22, 30))).isEqualTo(LocalTime.of(23, 0))
        assertThat(defaultReminderTime(clockAt(2026, 6, 10, 9, 0))).isEqualTo(LocalTime.of(10, 0))
        assertThat(defaultReminderTime(clockAt(2026, 6, 10, 0, 0))).isEqualTo(LocalTime.of(1, 0))
        assertThat(defaultReminderTime(clockAt(2026, 6, 10, 22, 59, 59))).isEqualTo(LocalTime.of(23, 0))
    }

    @Test
    fun defaultReminderTime_inTheLastHour_staysOnToday() {
        assertThat(defaultReminderTime(clockAt(2026, 6, 10, 23, 0))).isEqualTo(LocalTime.of(23, 59))
        assertThat(defaultReminderTime(clockAt(2026, 6, 10, 23, 10))).isEqualTo(LocalTime.of(23, 59))
        assertThat(defaultReminderTime(clockAt(2026, 6, 10, 23, 59, 59))).isEqualTo(LocalTime.of(23, 59))
    }
}
