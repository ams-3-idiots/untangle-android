package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * [ObserveHomeTodosUseCase]: `combine`s the repository's three raw streams (active / done parents +
 * the flat subtask stream) and joins each parent's children by `groupBy { parentId }`. Verifies the
 * join (children attach to their parent, in both sections), orphan children (no matching parent) are
 * dropped, and the empty fallback. The repository's observe* funcs return `Flow` (not suspend), so
 * they are stubbed with `every` + `flowOf`; the combined single emission is read via `.first()`.
 *
 * 두 부모 스트림은 **논리적 오늘**(#141)을 인자로 받는다 — join을 다루는 테스트들은 그 축에 관심이
 * 없어 `any()`로 두고, 날짜 계약 자체는 마지막 테스트가 따로 고정한다.
 */
class ObserveHomeTodosUseCaseTest {

    private val repository = mockk<TodoRepository>()
    private val useCase = ObserveHomeTodosUseCase(repository)

    @Test
    fun invoke_attachesChildrenToTheirParents_acrossActiveAndDone() = runTest {
        every { repository.observeActiveTasks(any()) } returns flowOf(listOf(todo(id = "p1"), todo(id = "p2")))
        every { repository.observeDoneTasks(any()) } returns flowOf(listOf(todo(id = "p3")))
        every { repository.observeSubtasks() } returns flowOf(
            listOf(
                subtask(id = "s1", parentId = "p1"),
                subtask(id = "s2", parentId = "p1"),
                subtask(id = "s3", parentId = "p3"),
            ),
        )

        val home = useCase().first()

        // Active/done partition preserved.
        assertThat(home.active.map { it.id }).containsExactly("p1", "p2").inOrder()
        assertThat(home.done.map { it.id }).containsExactly("p3")
        // Children joined onto the right parents.
        assertThat(home.active.first { it.id == "p1" }.subtasks.map { it.id }).containsExactly("s1", "s2")
        assertThat(home.active.first { it.id == "p2" }.subtasks).isEmpty()
        assertThat(home.done.first { it.id == "p3" }.subtasks.map { it.id }).containsExactly("s3")
    }

    @Test
    fun invoke_orphanChildWithNoMatchingParent_isDropped() = runTest {
        every { repository.observeActiveTasks(any()) } returns flowOf(listOf(todo(id = "p1")))
        every { repository.observeDoneTasks(any()) } returns flowOf(emptyList())
        every { repository.observeSubtasks() } returns flowOf(listOf(subtask(id = "orphan", parentId = "ghost")))

        val home = useCase().first()

        // The one parent gets no children; the orphan appears nowhere.
        assertThat(home.active.first { it.id == "p1" }.subtasks).isEmpty()
        assertThat(home.active.flatMap { it.subtasks } + home.done.flatMap { it.subtasks }).isEmpty()
    }

    @Test
    fun invoke_emptyStreams_yieldEmptyHome() = runTest {
        every { repository.observeActiveTasks(any()) } returns flowOf(emptyList())
        every { repository.observeDoneTasks(any()) } returns flowOf(emptyList())
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        val home = useCase().first()

        assertThat(home.active).isEmpty()
        assertThat(home.done).isEmpty()
    }

    @Test
    fun invoke_parentWithoutSubtasks_getsEmptyList() = runTest {
        every { repository.observeActiveTasks(any()) } returns flowOf(listOf(todo(id = "p1")))
        every { repository.observeDoneTasks(any()) } returns flowOf(emptyList())
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        val home = useCase().first()

        assertThat(home.active).hasSize(1)
        assertThat(home.active.single().subtasks).isEmpty()
    }

    @Test
    fun invoke_scopesBothParentStreamsToLogicalToday_andLeavesSubtasksUnfiltered() = runTest {
        val activeDay = slot<String>()
        val doneDay = slot<String>()
        every { repository.observeActiveTasks(capture(activeDay)) } returns flowOf(emptyList())
        every { repository.observeDoneTasks(capture(doneDay)) } returns flowOf(emptyList())
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        useCase().first()

        // 홈은 "오늘 배정분"만 본다 — 새벽 4시 경계의 논리적 오늘(#141). 04:00 직전/직후를 가르는
        // 규칙 자체는 core:common이 소유하므로 여기서는 재구현하지 않고 실제 값과 대조한다.
        val today = logicalTodayKey()
        assertThat(activeDay.captured).isEqualTo(today)
        assertThat(doneDay.captured).isEqualTo(today)
        // 두 부모 스트림은 반드시 **같은** 날짜여야 한다(각자 시계를 물어보면 경계에서 갈릴 수 있다).
        assertThat(activeDay.captured).isEqualTo(doneDay.captured)
        // 하위작업 스트림엔 날짜 축이 없다 — 부모가 걸러지면 groupBy 조인에서 자연히 떨어진다.
        verify(exactly = 1) { repository.observeSubtasks() }
    }
}
