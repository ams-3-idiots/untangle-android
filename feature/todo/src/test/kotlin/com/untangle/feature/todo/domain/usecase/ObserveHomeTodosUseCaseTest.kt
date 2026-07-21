package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import io.mockk.every
import io.mockk.mockk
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
 */
class ObserveHomeTodosUseCaseTest {

    private val repository = mockk<TodoRepository>()
    private val useCase = ObserveHomeTodosUseCase(repository)

    @Test
    fun invoke_attachesChildrenToTheirParents_acrossActiveAndDone() = runTest {
        every { repository.observeActiveTasks() } returns flowOf(listOf(todo(id = "p1"), todo(id = "p2")))
        every { repository.observeDoneTasks() } returns flowOf(listOf(todo(id = "p3")))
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
        every { repository.observeActiveTasks() } returns flowOf(listOf(todo(id = "p1")))
        every { repository.observeDoneTasks() } returns flowOf(emptyList())
        every { repository.observeSubtasks() } returns flowOf(listOf(subtask(id = "orphan", parentId = "ghost")))

        val home = useCase().first()

        // The one parent gets no children; the orphan appears nowhere.
        assertThat(home.active.first { it.id == "p1" }.subtasks).isEmpty()
        assertThat(home.active.flatMap { it.subtasks } + home.done.flatMap { it.subtasks }).isEmpty()
    }

    @Test
    fun invoke_emptyStreams_yieldEmptyHome() = runTest {
        every { repository.observeActiveTasks() } returns flowOf(emptyList())
        every { repository.observeDoneTasks() } returns flowOf(emptyList())
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        val home = useCase().first()

        assertThat(home.active).isEmpty()
        assertThat(home.done).isEmpty()
    }

    @Test
    fun invoke_parentWithoutSubtasks_getsEmptyList() = runTest {
        every { repository.observeActiveTasks() } returns flowOf(listOf(todo(id = "p1")))
        every { repository.observeDoneTasks() } returns flowOf(emptyList())
        every { repository.observeSubtasks() } returns flowOf(emptyList())

        val home = useCase().first()

        assertThat(home.active).hasSize(1)
        assertThat(home.active.single().subtasks).isEmpty()
    }
}
