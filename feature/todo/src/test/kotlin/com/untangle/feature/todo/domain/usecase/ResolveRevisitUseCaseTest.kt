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
 * [ResolveRevisitUseCase] — Revisit 표시 판정 (#141). `null` = 보여주지 않음(Skip).
 *
 * 두 가지가 계약이다: **하루 1회**(오늘 이미 봤으면 기록 조회조차 하지 않는다)와 **"오늘"의 기준**
 * (자정이 아니라 새벽 4시 경계 = core:common [logicalTodayKey]). 후자는 여기서 규칙을 다시
 * 구현하지 않고 **실제 함수 값과 대조**한다 — 03:59/04:00 경계 자체는 core:common의 테스트 소관.
 */
class ResolveRevisitUseCaseTest {

    private val repository = mockk<TodoRepository>()
    private val useCase = ResolveRevisitUseCase(repository)

    /** 논리적 오늘 — 판정의 기준값이자 "이미 봤다" 마커의 비교 대상. */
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

        // 하루 1회 판정은 마커만으로 끝난다 — 재진입마다 지난 날 행을 뒤지지 않는다.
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
        // 날짜가 넘어갔으면 다시 보여준다(마커가 오늘과 다르면 전부 "아직 안 봄").
        every { repository.observeLastRevisitDay() } returns flowOf("2026-01-01")
        coEvery { repository.lastDayRecord(any()) } returns record

        assertThat(useCase()).isEqualTo(record)
    }

    @Test
    fun invoke_neverShown_butNothingToShow_returnsNull() = runTest {
        // 첫 사용(오늘 이전 활동일 없음) / 그 날 행이 전부 사라짐 — 둘 다 레포지토리가 null로 접는다.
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

        // 레포지토리는 이 값보다 **이전** 날짜만 후보로 삼는다 — 기준일이 틀리면 어제 기록이 오늘로,
        // 혹은 오늘 기록이 회고로 새어 들어온다.
        assertThat(askedFor.captured).isEqualTo(today)
    }

    @Test
    fun invoke_readsTheMarkerAsAOneShotSnapshot() = runTest {
        // 마커는 계속 구독하지 않고 first() 스냅샷으로 읽는다 — 끝나지 않는 스트림(실제 DataStore가
        // 그렇다)이어도 판정이 곧바로 반환돼야 한다. 구독을 유지하면 CloseRevisit의 기록이 곧바로
        // 되먹임돼 화면이 스스로 닫히는 형태가 된다.
        every { repository.observeLastRevisitDay() } returns MutableStateFlow("2026-01-01")
        coEvery { repository.lastDayRecord(any()) } returns record

        assertThat(useCase()).isEqualTo(record)
    }
}
