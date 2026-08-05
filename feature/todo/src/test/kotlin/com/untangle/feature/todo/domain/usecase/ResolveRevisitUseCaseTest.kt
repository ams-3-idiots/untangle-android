package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.revisitEntry
import com.untangle.feature.todo.revisitRecord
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

    private val record = revisitRecord(
        entries = listOf(
            revisitEntry(id = "r1", title = "장보기", isDone = true),
            revisitEntry(id = "r2", title = "설거지", isDone = false),
        ),
    )

    @Test
    fun invoke_alreadyShownToday_returnsNull_withoutLookingUpTheRecord() = runTest {
        every { repository.observeLastRevisitDay() } returns flowOf(today)

        assertThat(useCase()).isNull()

        coVerify(exactly = 0) { repository.lastDayRecord(any()) }
    }

    @Test
    fun invoke_neverShown_returnsTheRecord() = runTest {
        every { repository.observeLastRevisitDay() } returns flowOf(null)
        coEvery { repository.lastDayRecord(any()) } returns record

        assertThat(useCase()).isEqualTo(record)
    }

    @Test
    fun invoke_shownOnAnEarlierDay_returnsTheRecord() = runTest {
        every { repository.observeLastRevisitDay() } returns flowOf("2026-01-01")
        coEvery { repository.lastDayRecord(any()) } returns record

        assertThat(useCase()).isEqualTo(record)
    }

    @Test
    fun invoke_neverShown_butNothingToShow_returnsNull() = runTest {
        every { repository.observeLastRevisitDay() } returns flowOf(null)
        coEvery { repository.lastDayRecord(any()) } returns null

        assertThat(useCase()).isNull()
    }

    @Test
    fun invoke_shownOnAnEarlierDay_butNothingToShow_returnsNull() = runTest {
        every { repository.observeLastRevisitDay() } returns flowOf("2026-01-01")
        coEvery { repository.lastDayRecord(any()) } returns null

        assertThat(useCase()).isNull()
    }

    @Test
    fun invoke_asksTheRecordForLogicalToday() = runTest {
        val askedFor = slot<String>()
        every { repository.observeLastRevisitDay() } returns flowOf(null)
        coEvery { repository.lastDayRecord(capture(askedFor)) } returns record

        useCase()

        // 레포지토리는 이 값보다 **이전** 날짜만 후보로 삼는다 — 기준일이 틀리면 오늘 기록이
        // 회고로 새어 들어온다.
        assertThat(askedFor.captured).isEqualTo(today)
    }

    @Test
    fun invoke_readsTheMarkerAsAOneShotSnapshot() = runTest {
        // 끝나지 않는 스트림(실제 DataStore가 그렇다)이어도 판정이 곧바로 반환돼야 한다.
        every { repository.observeLastRevisitDay() } returns MutableStateFlow("2026-01-01")
        coEvery { repository.lastDayRecord(any()) } returns record

        assertThat(useCase()).isEqualTo(record)
    }
}
