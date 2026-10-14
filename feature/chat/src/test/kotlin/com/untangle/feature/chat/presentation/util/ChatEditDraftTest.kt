package com.untangle.feature.chat.presentation.util

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.atWallClock
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

private val DAY = LocalDate.of(2026, 10, 5)

private fun instant(day: LocalDate, hour: Int, minute: Int, second: Int = 0): Instant =
    day.atWallClock(LocalTime.of(hour, minute, second))

private fun draft(
    plannedFor: LocalDate? = DAY,
    startTime: LocalTime? = null,
    remindAt: Instant? = null,
) = ChatEditDraft(
    title = "제목",
    memo = "",
    minutes = null,
    plannedFor = plannedFor,
    dateCleared = false,
    startTime = startTime,
    remindAt = remindAt,
    subtasks = emptyList(),
)

class ChatEditDraftTest {

    @Test
    fun `손대지 않은 초안은 서버가 준 원문을 그대로 돌려준다`() {
        val origin = TaskUiState(
            id = "p1",
            title = "제목",
            description = "메모",
            estimatedMinutes = 25,
            remindAt = "2026-10-05T04:30:30Z",
            plannedFor = "2026-10-05",
            plannedTime = "14:00",
        )
        val steps = listOf(SubtaskUiState("s1", "단계"))

        assertThat(origin.toEditDraft(steps).applyTo(origin)).isEqualTo(origin)
    }

    @Test
    fun `파싱할 수 없는 날짜 시각 알림은 null이고 날짜가 없으면 시각도 읽지 않는다`() {
        val garbage = TaskUiState(id = "p1", title = "t", remindAt = "내일", plannedFor = "10/5", plannedTime = "14:00")
        val noDay = TaskUiState(id = "p1", title = "t", plannedTime = "14:00")
        val badTime = TaskUiState(id = "p1", title = "t", plannedFor = "2026-10-05", plannedTime = "24:00")

        with(garbage.toEditDraft(emptyList())) {
            assertThat(plannedFor).isNull()
            assertThat(startTime).isNull()
            assertThat(remindAt).isNull()
        }
        assertThat(noDay.toEditDraft(emptyList()).startTime).isNull()
        assertThat(badTime.toEditDraft(emptyList()).startTime).isNull()
    }

    @Test
    fun `바뀐 칸만 새 형식으로 쓰고 날짜가 없으면 시각도 쓰지 않는다`() {
        val origin = TaskUiState(id = "p1", title = "t", plannedFor = "2026-10-05", plannedTime = "14:00:30")
        val base = origin.toEditDraft(emptyList())

        val moved = base.copy(
            plannedFor = DAY.plusDays(1),
            startTime = LocalTime.of(9, 5),
            remindAt = Instant.parse("2026-10-05T06:30:30Z"),
        ).applyTo(origin)

        assertThat(moved.plannedFor).isEqualTo("2026-10-06")
        assertThat(moved.plannedTime).isEqualTo("09:05")
        assertThat(moved.remindAt).isEqualTo("2026-10-05T06:30:30.000Z")

        val cleared = base.copy(plannedFor = null, startTime = null).applyTo(origin)
        assertThat(cleared.plannedFor).isNull()
        assertThat(cleared.plannedTime).isNull()
    }

    @Test
    fun `제목 메모 소요 시간은 초안 값으로 쓴다`() {
        val origin = TaskUiState(id = "p1", title = "옛 제목", description = "옛 메모", estimatedMinutes = 10)

        val applied = origin.toEditDraft(emptyList()).copy(title = "새 제목", memo = "새 메모", minutes = null).applyTo(origin)

        assertThat(applied.title).isEqualTo("새 제목")
        assertThat(applied.description).isEqualTo("새 메모")
        assertThat(applied.estimatedMinutes).isNull()
    }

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
                val result = draft(plannedFor = planned, startTime = start).withReminderBefore(0)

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
    fun `시작 시각 없는 할 일에는 알림 간격을 새로 걸 수 없다`() {
        assertThat(draft().withReminderBefore(30).remindAt).isNull()
    }

    @Test
    fun `시간을 지우면 알림도 함께 지워진다`() {
        val start = LocalTime.of(10, 0)
        val result = draft(startTime = start, remindAt = instant(DAY, 9, 30)).withSchedule(DAY, null, 30)

        assertThat(result.startTime).isNull()
        assertThat(result.remindAt).isNull()
    }

    @Test
    fun `시작 시각을 옮기면 알림이 같은 간격으로 따라가고 초도 보존한다`() {
        val result = draft(startTime = LocalTime.of(14, 0), remindAt = instant(DAY, 13, 30, 30))
            .withStartTime(LocalTime.of(16, 0), defaultDay = DAY)

        assertThat(result.startTime).isEqualTo(LocalTime.of(16, 0))
        assertThat(result.remindAt).isEqualTo(instant(DAY, 15, 30, 30))
    }

    @Test
    fun `날짜를 하루 옮기면 알림도 하루 뒤로 간다`() {
        val result = draft(startTime = LocalTime.of(14, 0), remindAt = instant(DAY, 13, 30, 30))
            .withSchedule(DAY.plusDays(1), LocalTime.of(14, 0), 30)

        assertThat(result.plannedFor).isEqualTo(DAY.plusDays(1))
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
    }

    @Test
    fun `시작 시각 없이 걸린 알림은 날짜를 바꿔도 시작 시각을 새로 정해도 남는다`() {
        val wallClock = instant(DAY, 9, 30)
        val origin = draft(remindAt = wallClock)

        assertThat(origin.withSchedule(DAY, null, null).remindAt).isEqualTo(wallClock)
        assertThat(origin.withSchedule(DAY.plusDays(1), null, null).remindAt).isEqualTo(wallClock)
        assertThat(origin.withSchedule(DAY.plusDays(1), LocalTime.of(10, 0), null).remindAt).isEqualTo(wallClock)
    }

    @Test
    fun `날짜가 없는 초안에 시작 시각을 정하면 기본 날이 붙는다`() {
        // 기본 날은 보낸 부모의 날짜(다른 날 일정), 없으면 오늘이다 — 어느 쪽이든 받은 날을 그대로 쓴다.
        val defaultDay = DAY.plusDays(3)

        val result = draft(plannedFor = null).withStartTime(LocalTime.of(10, 0), defaultDay)

        assertThat(result.plannedFor).isEqualTo(defaultDay)
        assertThat(result.startTime).isEqualTo(LocalTime.of(10, 0))
    }

    @Test
    fun `날짜가 없는 초안에서 시작 시각을 정했다 지우면 날짜도 다시 비워 처음과 같다`() {
        val defaultDay = DAY.plusDays(3)
        val origin = draft(plannedFor = null)

        val result = origin.withStartTime(LocalTime.of(10, 0), defaultDay).withStartTime(null, defaultDay)

        assertThat(result.unpinDefaultDay(origin, defaultDay)).isEqualTo(origin)
    }

    @Test
    fun `날짜가 없는 초안이라도 기본 날이 아닌 날짜나 시작 시각을 정했으면 그대로 둔다`() {
        val defaultDay = DAY.plusDays(3)
        val origin = draft(plannedFor = null)
        val otherDay = origin.withSchedule(defaultDay.plusDays(1), null, null)
        val timed = origin.withStartTime(LocalTime.of(10, 0), defaultDay)

        assertThat(otherDay.unpinDefaultDay(origin, defaultDay)).isEqualTo(otherDay)
        assertThat(timed.unpinDefaultDay(origin, defaultDay)).isEqualTo(timed)
    }

    @Test
    fun `날짜를 지우면 시작 시각과 알림도 비우고 카드에 지움으로 남는다`() {
        val origin = TaskUiState(
            id = "p1",
            title = "t",
            remindAt = "2026-10-05T04:30:00Z",
            plannedFor = "2026-10-05",
            plannedTime = "14:00",
        )

        val cleared = origin.toEditDraft(emptyList()).clearDate().applyTo(origin)

        assertThat(cleared).isEqualTo(origin.copy(plannedFor = null, plannedTime = null, remindAt = null, dateCleared = true))
        assertThat(cleared.toEditDraft(emptyList()).applyTo(cleared)).isEqualTo(cleared)
    }

    @Test
    fun `날짜를 지운 뒤 날짜를 고르면 지움이 풀린다`() {
        val result = draft().clearDate().withSchedule(DAY.plusDays(1), null, null)

        assertThat(result.dateCleared).isFalse()
        assertThat(result.plannedFor).isEqualTo(DAY.plusDays(1))
    }
}
