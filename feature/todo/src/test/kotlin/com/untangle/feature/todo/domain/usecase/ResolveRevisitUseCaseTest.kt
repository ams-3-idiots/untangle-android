package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * "오늘"의 기준(자정이 아니라 새벽 4시 경계)은 규칙을 다시 구현하지 않고 **실제 함수 값과 대조**한다
 * — 03:59/04:00 경계 자체는 core:common의 테스트 소관이다.
 */
class ResolveRevisitUseCaseTest {

    private val repository = mockk<TodoRepository>()
    private val useCase = ResolveRevisitUseCase(repository)

    private val today = logicalTodayKey()

    private val entries = listOf(
        todo(id = "r1", title = "장보기", status = TaskStatus.DONE),
        todo(id = "r2", title = "설거지", status = TaskStatus.ACTIVE),
    )

    @Test
    fun invoke_alreadyShownToday_returnsEmptyList_withoutLookingUpTodos() = runTest {
        every { repository.observeLastRevisitDay() } returns flowOf(today)

        assertThat(useCase()).isEmpty()

        coVerify(exactly = 0) { repository.lastDayTodos(any()) }
    }

    @Test
    fun invoke_neverShown_returnsTheTodos() = runTest {
        every { repository.observeLastRevisitDay() } returns flowOf(null)
        coEvery { repository.lastDayTodos(any()) } returns entries

        assertThat(useCase()).isEqualTo(entries)
    }

    @Test
    fun invoke_shownOnAnEarlierDay_returnsTheTodos() = runTest {
        every { repository.observeLastRevisitDay() } returns flowOf("2026-01-01")
        coEvery { repository.lastDayTodos(any()) } returns entries

        assertThat(useCase()).isEqualTo(entries)
    }

    @Test
    fun invoke_neverShown_butNothingToShow_returnsEmptyList() = runTest {
        every { repository.observeLastRevisitDay() } returns flowOf(null)
        coEvery { repository.lastDayTodos(any()) } returns emptyList()

        assertThat(useCase()).isEmpty()
    }

    @Test
    fun invoke_shownOnAnEarlierDay_butNothingToShow_returnsEmptyList() = runTest {
        every { repository.observeLastRevisitDay() } returns flowOf("2026-01-01")
        coEvery { repository.lastDayTodos(any()) } returns emptyList()

        assertThat(useCase()).isEmpty()
    }

    @Test
    fun invoke_asksTheTodosForLogicalToday() = runTest {
        val askedFor = slot<String>()
        every { repository.observeLastRevisitDay() } returns flowOf(null)
        coEvery { repository.lastDayTodos(capture(askedFor)) } returns entries

        useCase()

        // 레포지토리는 이 값보다 **이전** 날짜만 후보로 삼는다 — 기준일이 틀리면 오늘 기록이
        // 회고로 새어 들어온다.
        assertThat(askedFor.captured).isEqualTo(today)
    }

    @Test
    fun invoke_readsTheMarkerAsAOneShotSnapshot() = runTest {
        // 끝나지 않는 스트림(실제 DataStore가 그렇다)이어도 판정이 곧바로 반환돼야 한다.
        every { repository.observeLastRevisitDay() } returns MutableStateFlow("2026-01-01")
        coEvery { repository.lastDayTodos(any()) } returns entries

        assertThat(useCase()).isEqualTo(entries)
    }
}
