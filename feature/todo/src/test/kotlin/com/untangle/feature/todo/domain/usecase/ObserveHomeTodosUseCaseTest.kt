package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

/**
 * join을 다루는 테스트들은 날짜 축에 관심이 없어 `any()`로 두고, 날짜 계약 자체는 따로 고정한다.
 */
class ObserveHomeTodosUseCaseTest {

    private val repository = mockk<TodoRepository>()
    private val useCase = ObserveHomeTodosUseCase(repository)

    @Test
    fun invoke_attachesChildrenToTheirParents_acrossActiveAndDone() = runTest {
        every { repository.observeHomeTasks(any()) } returns flowOf(
            listOf(todo(id = "p1"), todo(id = "p2"), todo(id = "p3", status = TaskStatus.DONE)),
        )
        every { repository.observeSubtasks() } returns flowOf(
            listOf(
                subtask(id = "s1", parentId = "p1"),
                subtask(id = "s2", parentId = "p1"),
                subtask(id = "s3", parentId = "p3"),
            ),
        )

        val home = useCase().first()

        assertThat(home.active.map { it.id }).containsExactly("p1", "p2").inOrder()
        assertThat(home.done.map { it.id }).containsExactly("p3")
        assertThat(home.active.first { it.id == "p1" }.subtasks.map { it.id }).containsExactly("s1", "s2")
        assertThat(home.active.first { it.id == "p2" }.subtasks).isEmpty()
        assertThat(home.done.first { it.id == "p3" }.subtasks.map { it.id }).containsExactly("s3")
    }

    @Test
    fun invoke_orphanChildWithNoMatchingParent_isDropped() = runTest {
        every { repository.observeHomeTasks(any()) } returns flowOf(listOf(todo(id = "p1")))
        every { repository.observeSubtasks() } returns flowOf(listOf(subtask(id = "orphan", parentId = "ghost")))

        val home = useCase().first()

        assertThat(home.active.first { it.id == "p1" }.subtasks).isEmpty()
        assertThat(home.active.flatMap { it.subtasks } + home.done.flatMap { it.subtasks }).isEmpty()
    }

    @Test
    fun invoke_emptyStreams_yieldEmptyHome() = runTest {
        every { repository.observeHomeTasks(any()) } returns flowOf(emptyList())
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        val home = useCase().first()

        assertThat(home.active).isEmpty()
        assertThat(home.done).isEmpty()
    }

    @Test
    fun invoke_parentWithoutSubtasks_getsEmptyList() = runTest {
        every { repository.observeHomeTasks(any()) } returns flowOf(listOf(todo(id = "p1")))
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        val home = useCase().first()

        assertThat(home.active).hasSize(1)
        assertThat(home.active.single().subtasks).isEmpty()
    }

    @Test
    fun invoke_subscribesToASingleParentStream() = runTest {
        every { repository.observeHomeTasks(any()) } returns flowOf(emptyList())
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        useCase().first()

        // 부모를 두 스트림으로 되돌리면 각 스트림이 따로 재방출해 status 전이 중 한 행이 양쪽에
        // 동시에 실린다 — 홈은 그 둘을 한 key 공간에 이어 붙인다.
        verify(exactly = 1) { repository.observeHomeTasks(any()) }
    }

    @Test
    fun invoke_splitsByStatus_keepingTheStreamsOwnOrder() = runTest {
        val rows = listOf(
            todo(id = "a1"),
            todo(id = "a2"),
            todo(id = "a3"),
            todo(id = "d1", status = TaskStatus.DONE),
            todo(id = "d2", status = TaskStatus.DONE),
        )
        every { repository.observeHomeTasks(any()) } returns flowOf(rows)
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        val home = useCase().first()

        assertThat(home.active.map { it.id }).containsExactly("a1", "a2", "a3").inOrder()
        assertThat(home.done.map { it.id }).containsExactly("d1", "d2").inOrder()
        // 화면이 두 블록을 이어 붙이므로, 스트림이 준 순서(DAO 정렬)가 그대로 화면 순서여야 한다.
        assertThat((home.active + home.done).map { it.id }).isEqualTo(rows.map { it.id })
    }

    @Test
    fun invoke_activeBlock_ordersByRemindAt_withUnsetRowsLast() = runTest {
        val nine = Instant.parse("2026-09-09T09:00:00Z")
        every { repository.observeHomeTasks(any()) } returns flowOf(
            listOf(
                todo(id = "none1"),
                todo(id = "late", remindAt = nine.plusSeconds(3600)),
                todo(id = "none2"),
                todo(id = "early", remindAt = nine),
            ),
        )
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        val home = useCase().first()

        // 시각 없는 둘의 상대 순서 = 스트림이 준 순서 — 중요도·sort_order 정렬이 그대로 살아난다.
        assertThat(home.active.map { it.id })
            .containsExactly("early", "late", "none1", "none2").inOrder()
    }

    @Test
    fun invoke_doneBlock_staysLast_evenWhenItsRowsHaveEarlierReminders() = runTest {
        val nine = Instant.parse("2026-09-09T09:00:00Z")
        every { repository.observeHomeTasks(any()) } returns flowOf(
            listOf(
                todo(id = "a1"),
                todo(id = "a2", remindAt = nine.plusSeconds(3600)),
                todo(id = "d1", status = TaskStatus.DONE, remindAt = nine),
            ),
        )
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        val home = useCase().first()

        assertThat((home.active + home.done).map { it.id })
            .containsExactly("a2", "a1", "d1").inOrder()
    }

    @Test
    fun invoke_acrossAStatusTransition_neverPutsTheSameIdInBothLists() = runTest {
        val rows = MutableStateFlow(listOf(todo(id = "t1"), todo(id = "t2")))
        every { repository.observeHomeTasks(any()) } returns rows
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        // Unconfined이라 상류 변경이 그 자리에서 방출로 이어진다 — 중간 상태가 하나라도 새어 나오면
        // 이 목록에 그대로 남는다.
        val emissions = mutableListOf<TodoHome>()
        val collecting = launch(UnconfinedTestDispatcher(testScheduler)) { useCase().toList(emissions) }

        rows.value = listOf(todo(id = "t2"), todo(id = "t1", status = TaskStatus.DONE))
        collecting.cancel()

        // 전이를 실제로 관찰했다는 확인 — 이게 없으면 중복 단언이 vacuous하다.
        assertThat(emissions).hasSize(2)
        emissions.forEach { assertNoDuplicateIds(it) }
        val transitioned = emissions.last()
        assertThat(transitioned.active.map { it.id }).containsExactly("t2")
        assertThat(transitioned.done.map { it.id }).containsExactly("t1")
    }

    @Test
    fun invoke_scopesTheParentStreamToLogicalToday_andLeavesSubtasksUnfiltered() = runTest {
        val homeDay = slot<String>()
        every { repository.observeHomeTasks(capture(homeDay)) } returns flowOf(emptyList())
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        useCase().first()

        assertThat(homeDay.captured).isEqualTo(logicalTodayKey())
        verify(exactly = 1) { repository.observeSubtasks() }
    }

    /** 두 블록은 한 LazyColumn key 공간을 쓴다 — id가 겹치는 방출이 하나라도 새면 목록이 죽는다. */
    private fun assertNoDuplicateIds(home: TodoHome) {
        assertThat((home.active + home.done).map { it.id }).containsNoDuplicates()
    }
}
