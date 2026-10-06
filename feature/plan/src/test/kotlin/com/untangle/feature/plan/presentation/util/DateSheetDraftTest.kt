package com.untangle.feature.plan.presentation.util

import androidx.compose.runtime.saveable.SaverScope
import com.google.common.truth.Truth.assertThat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Test

private val TODAY = LocalDate.of(2026, 10, 6)
private val START = LocalTime.of(14, 30)

class DateSheetDraftTest {

    private val scope = object : SaverScope {
        override fun canBeSaved(value: Any) = true
    }

    private fun roundTrip(draft: DateSheetDraft): DateSheetDraft? {
        val saved = with(DateSheetDraft.Saver) { scope.save(draft) }
        return DateSheetDraft.Saver.restore(saved!!)
    }

    @Test
    fun `날짜가 없는 초안은 확정할 수 없고 날짜를 고르면 확정할 수 있다`() {
        val opened = DateSheetDraft(day = null, startTime = START, remindBeforeMinutes = 10)

        assertThat(opened.canConfirm).isFalse()
        assertThat(opened.pick(TODAY, TODAY).canConfirm).isTrue()
    }

    @Test
    fun `빠른 선택은 날짜만 바꾸고 시작 시각과 알림 간격은 그대로 둔다`() {
        val opened = DateSheetDraft(day = TODAY, startTime = START, remindBeforeMinutes = 10)

        listOf(TODAY, TODAY.plusDays(1), nextWeekStart(TODAY)).forEach { date ->
            assertThat(opened.pick(date, TODAY)).isEqualTo(opened.copy(day = date))
        }
    }

    @Test
    fun `다음 주는 다음 주 월요일이다 월요일이면 7일 뒤 일요일이면 하루 뒤다`() {
        val monday = LocalDate.of(2026, 10, 5)
        val sunday = LocalDate.of(2026, 10, 11)

        assertThat(nextWeekStart(monday)).isEqualTo(monday.plusDays(7))
        assertThat(nextWeekStart(sunday)).isEqualTo(sunday.plusDays(1))
        assertThat(nextWeekStart(TODAY).dayOfWeek).isEqualTo(DayOfWeek.MONDAY)
        assertThat(nextWeekStart(TODAY)).isGreaterThan(TODAY)
    }

    @Test
    fun `시작 시각을 비우면 알림 간격도 함께 비고 날짜는 남는다`() {
        val draft = DateSheetDraft(day = TODAY, startTime = START, remindBeforeMinutes = 10)

        assertThat(draft.clearStartTime()).isEqualTo(DateSheetDraft(day = TODAY, startTime = null, remindBeforeMinutes = null))
    }

    @Test
    fun `지난 날짜로 열린 초안은 그 날로 확정할 수 있고 다른 날을 고르면 돌아갈 수 없다`() {
        val past = TODAY.minusDays(3)
        val opened = DateSheetDraft(day = past, startTime = null, remindBeforeMinutes = null)

        assertThat(opened.canConfirm).isTrue()
        assertThat(opened.pick(past, TODAY).day).isEqualTo(past)
        assertThat(opened.pick(past.minusDays(1), TODAY)).isEqualTo(opened)
        assertThat(opened.pick(TODAY.minusDays(1), TODAY)).isEqualTo(opened)

        val moved = opened.pick(TODAY.plusDays(1), TODAY)

        assertThat(moved.day).isEqualTo(TODAY.plusDays(1))
        assertThat(moved.pick(past, TODAY)).isEqualTo(moved)
        assertThat(moved.isSelectable(past, TODAY)).isFalse()
    }

    @Test
    fun `0시와 23시 59분의 시작 시각도 그대로 담기고 날짜는 바뀌지 않는다`() {
        val opened = DateSheetDraft(day = TODAY, startTime = null, remindBeforeMinutes = null)

        listOf(LocalTime.MIDNIGHT, LocalTime.of(23, 59)).forEach { time ->
            assertThat(opened.setStartTime(time)).isEqualTo(opened.copy(startTime = time))
        }
    }

    @Test
    fun `저장하고 복원해도 값이 그대로이고 비어 있는 값도 비어 있다`() {
        val drafts = listOf(
            DateSheetDraft(day = TODAY, startTime = START, remindBeforeMinutes = 10),
            DateSheetDraft(day = TODAY.minusDays(3), startTime = LocalTime.of(23, 59), remindBeforeMinutes = 0),
            DateSheetDraft(day = TODAY, startTime = LocalTime.MIDNIGHT, remindBeforeMinutes = null),
            DateSheetDraft(day = TODAY, startTime = START, remindBeforeMinutes = 30),
            DateSheetDraft(day = null, startTime = null, remindBeforeMinutes = null),
        )

        drafts.forEach { assertThat(roundTrip(it)).isEqualTo(it) }
    }

    @Test
    fun `알림 간격은 null과 0과 정해진 값은 각 항목이고 그 밖의 하루 안 간격은 직접 입력이다`() {
        assertThat(reminderOptionOf(null)).isEqualTo(ReminderOption.NONE)
        assertThat(reminderOptionOf(0)).isEqualTo(ReminderOption.ON_TIME)
        assertThat(reminderOptionOf(5)).isEqualTo(ReminderOption.BEFORE_5)
        assertThat(reminderOptionOf(30)).isEqualTo(ReminderOption.BEFORE_30)
        assertThat(reminderOptionOf(60)).isEqualTo(ReminderOption.BEFORE_60)
        assertThat(reminderOptionOf(1440)).isEqualTo(ReminderOption.DAY_BEFORE)
        listOf(1, 45, 90, 1435).forEach { assertThat(reminderOptionOf(it)).isEqualTo(ReminderOption.CUSTOM) }
    }

    @Test
    fun `음수와 하루를 넘는 알림 간격은 어느 항목도 아니다`() {
        listOf(-1, 1441, 2880).forEach { assertThat(reminderOptionOf(it)).isNull() }
    }

    @Test
    fun `알림 시각은 초를 버린 뒤 시작 시각과의 분 차이로 되돌린다`() {
        val startAt = Instant.parse("2026-10-06T15:00:00Z")

        assertThat(minutesBefore(startAt, Instant.parse("2026-10-06T15:00:30Z"))).isEqualTo(0)
        assertThat(minutesBefore(startAt, Instant.parse("2026-10-06T14:30:00Z"))).isEqualTo(30)
        assertThat(minutesBefore(startAt, Instant.parse("2026-10-06T14:59:30Z"))).isEqualTo(1)
        assertThat(minutesBefore(startAt, Instant.parse("2026-10-06T15:10:00Z"))).isEqualTo(-10)
        assertThat(minutesBefore(startAt, Instant.parse("2026-10-05T14:59:00Z"))).isEqualTo(1441)

        assertThat(reminderOptionOf(minutesBefore(startAt, Instant.parse("2026-10-06T15:00:30Z")))).isEqualTo(ReminderOption.ON_TIME)
        assertThat(reminderOptionOf(minutesBefore(startAt, Instant.parse("2026-10-06T14:30:00Z")))).isEqualTo(ReminderOption.BEFORE_30)
        assertThat(reminderOptionOf(minutesBefore(startAt, Instant.parse("2026-10-06T14:59:30Z")))).isEqualTo(ReminderOption.CUSTOM)
        assertThat(reminderOptionOf(minutesBefore(startAt, Instant.parse("2026-10-06T15:10:00Z")))).isNull()
        assertThat(reminderOptionOf(minutesBefore(startAt, Instant.parse("2026-10-05T14:59:00Z")))).isNull()
    }

    @Test
    fun `시작 시각이 없으면 알림 간격을 골라도 초안이 바뀌지 않는다`() {
        val draft = DateSheetDraft(day = TODAY, startTime = null, remindBeforeMinutes = null)

        assertThat(draft.setRemindBefore(30)).isEqualTo(draft)
    }

    @Test
    fun `알림이 없을 때 시작 시각을 정해도 알림 간격은 null로 남는다`() {
        val draft = DateSheetDraft(day = TODAY, startTime = null, remindBeforeMinutes = null)

        assertThat(draft.setStartTime(START).remindBeforeMinutes).isNull()
    }

    @Test
    fun `알림 간격을 고른 뒤 시작 시각을 바꿔도 간격이 남는다`() {
        val draft = DateSheetDraft(day = TODAY, startTime = START, remindBeforeMinutes = null)
            .setRemindBefore(30)
            .setStartTime(LocalTime.of(9, 0))

        assertThat(draft.remindBeforeMinutes).isEqualTo(30)
        assertThat(draft.startTime).isEqualTo(LocalTime.of(9, 0))
    }

    @Test
    fun `알림을 끄면 시작 시각은 남고 이어서 시작 시각을 바꿔도 알림은 꺼져 있다`() {
        val off = DateSheetDraft(day = TODAY, startTime = START, remindBeforeMinutes = 30).setRemindBefore(null)

        assertThat(off.startTime).isEqualTo(START)
        assertThat(off.remindBeforeMinutes).isNull()
        assertThat(off.setStartTime(LocalTime.of(9, 0)).remindBeforeMinutes).isNull()
    }
}
