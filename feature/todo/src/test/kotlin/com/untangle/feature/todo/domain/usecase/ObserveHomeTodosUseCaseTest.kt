package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.todo
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

class ObserveHomeTodosUseCaseTest {

    private val repository = mockk<TodoRepository>()
    private val useCase = ObserveHomeTodosUseCase(repository)

    @Test
    fun invoke_emptyStream_yieldsEmptyHome() = runTest {
        every { repository.observeHomeTasks() } returns flowOf(emptyList())

        val home = useCase().first()

        assertThat(home.active).isEmpty()
        assertThat(home.done).isEmpty()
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
        every { repository.observeHomeTasks() } returns flowOf(rows)

        val home = useCase().first()

        assertThat(home.active.map { it.id }).containsExactly("a1", "a2", "a3").inOrder()
        assertThat(home.done.map { it.id }).containsExactly("d1", "d2").inOrder()
        // 화면이 두 블록을 이어 붙이므로, 스트림이 준 순서(DAO 정렬)가 그대로 화면 순서여야 한다.
        assertThat((home.active + home.done).map { it.id }).isEqualTo(rows.map { it.id })
    }

    @Test
    fun invoke_activeBlock_ordersByRemindAt_withUnsetRowsLast() = runTest {
        val nine = Instant.parse("2026-09-09T09:00:00Z")
        every { repository.observeHomeTasks() } returns flowOf(
            listOf(
                todo(id = "none1"),
                todo(id = "late", remindAt = nine.plusSeconds(3600)),
                todo(id = "none2"),
                todo(id = "early", remindAt = nine),
            ),
        )

        val home = useCase().first()

        // 시각 없는 둘의 상대 순서 = 스트림이 준 순서 — 중요도·sort_order 정렬이 그대로 살아난다.
        assertThat(home.active.map { it.id })
            .containsExactly("early", "late", "none1", "none2").inOrder()
    }

    @Test
    fun invoke_doneBlock_staysLast_evenWhenItsRowsHaveEarlierReminders() = runTest {
        val nine = Instant.parse("2026-09-09T09:00:00Z")
        every { repository.observeHomeTasks() } returns flowOf(
            listOf(
                todo(id = "a1"),
                todo(id = "a2", remindAt = nine.plusSeconds(3600)),
                todo(id = "d1", status = TaskStatus.DONE, remindAt = nine),
            ),
        )

        val home = useCase().first()

        assertThat((home.active + home.done).map { it.id })
            .containsExactly("a2", "a1", "d1").inOrder()
    }

    @Test
    fun invoke_acrossAStatusTransition_neverPutsTheSameIdInBothLists() = runTest {
        val rows = MutableStateFlow(listOf(todo(id = "t1"), todo(id = "t2")))
        every { repository.observeHomeTasks() } returns rows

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

    /** 두 블록은 한 LazyColumn key 공간을 쓴다 — id가 겹치는 방출이 하나라도 새면 목록이 죽는다. */
    private fun assertNoDuplicateIds(home: TodoHome) {
        assertThat((home.active + home.done).map { it.id }).containsNoDuplicates()
    }
}
