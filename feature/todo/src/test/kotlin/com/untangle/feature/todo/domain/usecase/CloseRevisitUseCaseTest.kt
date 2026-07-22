package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.repository.TodoRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * [CloseRevisitUseCase] — Revisit CTA로 하루 리셋을 확정한다 (#141). 두 쓰기(지난 활성분 보관 →
 * 표시 이력 기록)의 **순서가 계약**이라, 여기서는 값보다 순서와 실패 시의 복구 성질을 고정한다.
 *
 * 순서를 뒤집으면 "이력은 남았는데 지난 할 일은 활성인 채 홈에 섞여 있는" 상태로 굳어 복구 경로가
 * 사라진다 — 그래서 보관이 실패하면 마커도 남지 않아야 한다(다음 진입에서 재시도).
 * 레포지토리는 Unit 반환 suspend만 쓰므로 `relaxUnitFun` mockk로 충분하다.
 */
class CloseRevisitUseCaseTest {

    private val repository = mockk<TodoRepository>(relaxUnitFun = true)
    private val useCase = CloseRevisitUseCase(repository)

    @Test
    fun invoke_archivesStaleActiveBeforeRecordingTheMarker() = runTest {
        useCase()

        coVerifyOrder {
            repository.archiveStaleActive(any())
            repository.setLastRevisitDay(any())
        }
    }

    @Test
    fun invoke_bothStepsUseTheSameLogicalToday() = runTest {
        val archivedBefore = slot<String>()
        val markedDay = slot<String>()
        coEvery { repository.archiveStaleActive(capture(archivedBefore)) } returns Unit
        coEvery { repository.setLastRevisitDay(capture(markedDay)) } returns Unit

        useCase()

        // 기준일은 core:common의 논리적 오늘(새벽 4시 경계) — 규칙을 재구현하지 않고 실값과 대조한다.
        val today = logicalTodayKey()
        assertThat(archivedBefore.captured).isEqualTo(today)
        assertThat(markedDay.captured).isEqualTo(today)
        // 둘이 갈리면 "보관한 날"과 "봤다고 기록한 날"이 어긋난다.
        assertThat(archivedBefore.captured).isEqualTo(markedDay.captured)
    }

    @Test
    fun invoke_archiveFails_markerIsNotWritten_andTheFailurePropagates() = runTest {
        val boom = IllegalStateException("db down")
        coEvery { repository.archiveStaleActive(any()) } throws boom

        val thrown = runCatching { useCase() }.exceptionOrNull()

        assertThat(thrown).isSameInstanceAs(boom)
        // 마커가 없어야 다음 진입에서 Revisit이 다시 뜨고 보관을 재시도한다(복구 경로).
        coVerify(exactly = 0) { repository.setLastRevisitDay(any()) }
    }
}
