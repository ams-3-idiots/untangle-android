package com.untangle.feature.todo.presentation.contract.state

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.todo
import org.junit.Test
import java.time.Instant

class TodoInboxUiStateTest {

    @Test
    fun `미완료가 완료보다 먼저 온다`() {
        val state = uiState(
            done("d1", at = "2026-09-16T12:00:00.000Z"),
            todo(id = "a1"),
        )

        assertThat(state.items.map { it.id }).containsExactly("a1", "d1").inOrder()
    }

    @Test
    fun `완료끼리는 나중에 완료한 것이 위에 온다`() {
        val state = uiState(
            done("d1", at = "2026-09-16T12:00:00.000Z"),
            done("d2", at = "2026-09-16T18:30:00.000Z"),
            done("d3", at = "2026-09-16T09:10:00.000Z"),
        )

        assertThat(state.done.map { it.id }).containsExactly("d2", "d1", "d3").inOrder()
    }

    @Test
    fun `완료 시각이 없는 행은 완료 묶음의 맨 아래다`() {
        val state = uiState(
            done("d0", at = null),
            done("d1", at = "2026-09-16T12:00:00.000Z"),
            todo(id = "a1"),
        )

        assertThat(state.items.map { it.id }).containsExactly("a1", "d1", "d0").inOrder()
    }

    private fun uiState(vararg todos: Todo) =
        todos.toList().toUiState(collapsedIds = emptySet(), completingIds = emptySet())
            as TodoInboxUiState.Success

    private fun done(id: String, at: String?) =
        todo(id = id, status = TaskStatus.DONE, completedAt = at?.let(Instant::parse))
}
