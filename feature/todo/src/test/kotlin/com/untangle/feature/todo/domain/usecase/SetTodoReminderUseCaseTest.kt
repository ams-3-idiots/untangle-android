package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.repository.TodoRepository
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class SetTodoReminderUseCaseTest {

    private val repository = mockk<TodoRepository>(relaxUnitFun = true)

    private val zone = ZoneId.of("Asia/Seoul")

    private fun useCaseAt(nowLocal: LocalDateTime) =
        SetTodoReminderUseCase(repository, Clock.fixed(nowLocal.atZone(zone).toInstant(), zone))

    private fun instantAt(local: LocalDateTime) = local.atZone(zone).toInstant()

    /** 04:00 = 논리적 하루의 시작이라, 그 경계 순간 자체가 아니면 오늘의 04:00은 이미 지난 시각이다. */
    private val dayStart = LocalDateTime.of(2026, 9, 9, 4, 0)

    @Test
    fun invoke_beforeDayStartHour_savesNextCalendarDate() = runTest {
        val saved = slot<Instant>()
        val useCase = useCaseAt(dayStart)

        val result = useCase("id1", LocalTime.of(3, 59))

        assertThat(result).isTrue()
        coVerify(exactly = 1) { repository.setRemindAt("id1", capture(saved)) }
        assertThat(saved.captured).isEqualTo(instantAt(LocalDateTime.of(2026, 9, 10, 3, 59)))
    }

    @Test
    fun invoke_atDayStartHour_savesSameCalendarDate() = runTest {
        val saved = slot<Instant>()
        val useCase = useCaseAt(dayStart)

        val result = useCase("id1", LocalTime.of(4, 0))

        assertThat(result).isTrue()
        coVerify(exactly = 1) { repository.setRemindAt("id1", capture(saved)) }
        assertThat(saved.captured).isEqualTo(instantAt(LocalDateTime.of(2026, 9, 9, 4, 0)))
    }

    @Test
    fun invoke_pastTime_returnsFalse_andNeverSaves() = runTest {
        val useCase = useCaseAt(LocalDateTime.of(2026, 9, 9, 10, 0))

        val result = useCase("id1", LocalTime.of(9, 0))

        assertThat(result).isFalse()
        coVerify(exactly = 0) { repository.setRemindAt(any(), any()) }
    }

    @Test
    fun invoke_null_clearsReminder() = runTest {
        val useCase = useCaseAt(LocalDateTime.of(2026, 9, 9, 10, 0))

        val result = useCase("id1", null)

        assertThat(result).isTrue()
        coVerify(exactly = 1) { repository.setRemindAt("id1", null) }
    }
}
