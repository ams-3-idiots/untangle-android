package com.untangle.core.ui.component

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.atWallClock
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

private val DAY = LocalDate.of(2026, 10, 5)

private fun instant(day: LocalDate, hour: Int, minute: Int, second: Int = 0): Instant =
    day.atWallClock(LocalTime.of(hour, minute, second))

private fun draft(day: LocalDate? = DAY, startTime: LocalTime? = null, remindAt: Instant? = null) =
    ScheduleDraft(day = day, startTime = startTime, remindAt = remindAt)

class ScheduleDraftTest {

    @Test
    fun `알림 간격은 시작 시각에서 알림까지의 분이고 시작 시각이 없으면 없다`() {
        val start = LocalTime.of(14, 0)

        assertThat(draft(startTime = start, remindAt = instant(DAY, 13, 30)).reminderInterval()).isEqualTo(30)
        assertThat(draft(startTime = start).reminderInterval()).isNull()
        assertThat(draft(remindAt = instant(DAY, 9, 30)).reminderInterval()).isNull()
    }

    @Test
    fun `알림 간격을 정하면 그 날짜 위의 시작 시각에서 앞선 시각으로 건다`() {
        listOf(DAY.minusDays(1), DAY.plusDays(1)).forEach { planned ->
            listOf(LocalTime.of(15, 0), LocalTime.of(2, 0)).forEach { start ->
                val result = draft(day = planned, startTime = start).withReminderBefore(0)

                assertThat(result.remindAt).isEqualTo(planned.atWallClock(start))
            }
        }
    }

    @Test
    fun `자정 직후 시작에 30분 일찍이면 전날 23시 40분에 건다`() {
        val result = draft(startTime = LocalTime.of(0, 10)).withReminderBefore(30)

        assertThat(result.remindAt).isEqualTo(instant(DAY.minusDays(1), 23, 40))
    }

    @Test
    fun `날짜나 시작 시각이 없으면 알림 간격을 새로 걸 수 없다`() {
        assertThat(draft().withReminderBefore(30).remindAt).isNull()
        assertThat(draft(day = null).withReminderBefore(30).remindAt).isNull()
    }

    @Test
    fun `시간을 지우면 알림도 함께 지워진다`() {
        val start = LocalTime.of(10, 0)
        val result = draft(startTime = start, remindAt = instant(DAY, 9, 30)).withSchedule(DAY, null, 30)

        assertThat(result.startTime).isNull()
        assertThat(result.remindAt).isNull()
    }

    @Test
    fun `날짜를 하루 옮기면 알림도 하루 뒤로 가고 초도 보존한다`() {
        val result = draft(startTime = LocalTime.of(14, 0), remindAt = instant(DAY, 13, 30, 30))
            .withSchedule(DAY.plusDays(1), LocalTime.of(14, 0), 30)

        assertThat(result.day).isEqualTo(DAY.plusDays(1))
        assertThat(result.remindAt).isEqualTo(instant(DAY.plusDays(1), 13, 30, 30))
    }

    @Test
    fun `날짜 시트에서 다른 간격이나 없음을 고르면 옮긴 일정 위에서 그 값으로 다시 계산한다`() {
        val start = LocalTime.of(14, 0)
        val origin = draft(startTime = start, remindAt = instant(DAY, 13, 30, 30))

        assertThat(origin.withSchedule(DAY.plusDays(1), start, 5).remindAt).isEqualTo(instant(DAY.plusDays(1), 13, 55))
        assertThat(origin.withSchedule(DAY.plusDays(1), start, null).remindAt).isNull()
    }

    @Test
    fun `시작 시각 없이 걸린 알림은 null을 보내면 지워진다`() {
        assertThat(draft(remindAt = instant(DAY, 9, 30)).withReminderBefore(null).remindAt).isNull()
        assertThat(draft(day = null, remindAt = instant(DAY, 9, 30)).withReminderBefore(null).remindAt).isNull()
    }

    @Test
    fun `시작 시각 없이 걸린 알림은 날짜를 정해도 시작 시각을 새로 정해도 남는다`() {
        val wallClock = instant(DAY, 9, 30)

        assertThat(draft(remindAt = wallClock).withSchedule(DAY.plusDays(1), null, null).remindAt).isEqualTo(wallClock)
        assertThat(draft(remindAt = wallClock).withSchedule(DAY.plusDays(1), LocalTime.of(10, 0), null).remindAt)
            .isEqualTo(wallClock)
        assertThat(draft(day = null, remindAt = wallClock).withSchedule(DAY, null, null).remindAt).isEqualTo(wallClock)
    }

    @Test
    fun `날짜를 비우면 시작 시각과 알림도 비운다`() {
        val result = draft(startTime = LocalTime.of(14, 0), remindAt = instant(DAY, 13, 30)).withSchedule(null, LocalTime.of(14, 0), 30)

        assertThat(result).isEqualTo(ScheduleDraft(day = null, startTime = null, remindAt = null))
    }
}
