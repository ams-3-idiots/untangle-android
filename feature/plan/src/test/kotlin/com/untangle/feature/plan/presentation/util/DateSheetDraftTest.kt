package com.untangle.feature.plan.presentation.util

import androidx.compose.runtime.saveable.SaverScope
import com.google.common.truth.Truth.assertThat
import java.time.DayOfWeek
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
    fun `확정 전에는 초안을 고쳐도 열 때의 값이 그대로이고 날짜가 없으면 확정할 수 없다`() {
        val opened = DateSheetDraft(day = null, startTime = START, remindBeforeMinutes = 10)

        val edited = opened.pick(TODAY, TODAY).setStartTime(LocalTime.of(9, 0)).clearStartTime()

        assertThat(opened).isEqualTo(DateSheetDraft(day = null, startTime = START, remindBeforeMinutes = 10))
        assertThat(opened.canConfirm).isFalse()
        assertThat(edited.canConfirm).isTrue()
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

        val moved = opened.pick(TODAY.plusDays(1), TODAY)

        assertThat(moved.day).isEqualTo(TODAY.plusDays(1))
        assertThat(moved.pick(past, TODAY)).isEqualTo(moved)
        assertThat(moved.isSelectable(past, TODAY)).isFalse()
    }

    @Test
    fun `0시부터 23시 59분까지 모든 시작 시각이 그대로 담기고 날짜는 바뀌지 않는다`() {
        val opened = DateSheetDraft(day = TODAY, startTime = null, remindBeforeMinutes = null)

        for (minuteOfDay in 0 until 24 * 60) {
            val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)

            val edited = opened.setStartTime(time)

            assertThat(edited.startTime).isEqualTo(time)
            assertThat(edited.day).isEqualTo(TODAY)
        }
    }

    @Test
    fun `저장하고 복원해도 값이 그대로이고 비어 있는 값도 비어 있다`() {
        val drafts = listOf(
            DateSheetDraft(day = TODAY, startTime = START, remindBeforeMinutes = 10),
            DateSheetDraft(day = TODAY.minusDays(3), startTime = LocalTime.of(23, 59), remindBeforeMinutes = 0),
            DateSheetDraft(day = TODAY, startTime = LocalTime.MIDNIGHT, remindBeforeMinutes = null),
            DateSheetDraft(day = null, startTime = null, remindBeforeMinutes = null),
        )

        drafts.forEach { assertThat(roundTrip(it)).isEqualTo(it) }
    }
}
