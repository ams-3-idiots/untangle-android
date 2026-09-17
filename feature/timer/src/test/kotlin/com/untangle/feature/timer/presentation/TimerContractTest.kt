package com.untangle.feature.timer.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.timer.domain.model.Subtask
import com.untangle.feature.timer.domain.model.Task
import org.junit.Test
import java.time.Instant

class TimerContractTest {

    @Test
    fun `미완료가 완료보다 먼저 온다`() {
        val state = state(
            subtask("s1", completedAt = "2026-09-16T12:48:00.000Z"),
            subtask("s2"),
        )

        assertThat(state.orderedSubtasks.map { it.id }).containsExactly("s2", "s1").inOrder()
    }

    @Test
    fun `완료끼리는 나중에 완료한 것이 위에 온다`() {
        val state = state(
            subtask("s1", completedAt = "2026-09-16T12:48:00.000Z"),
            subtask("s2", completedAt = "2026-09-16T13:00:00.000Z"),
            subtask("s3", completedAt = "2026-09-16T12:38:00.000Z"),
        )

        assertThat(state.orderedSubtasks.map { it.id }).containsExactly("s2", "s1", "s3").inOrder()
    }

    @Test
    fun `완료 시각이 없는 행은 완료 묶음의 맨 아래다`() {
        val state = state(
            subtask("s0", completedAt = null, isDone = true),
            subtask("s1", completedAt = "2026-09-16T12:48:00.000Z"),
            subtask("s2"),
        )

        assertThat(state.orderedSubtasks.map { it.id }).containsExactly("s2", "s1", "s0").inOrder()
    }

    private fun state(vararg subtasks: Subtask) =
        TimerContract.State(task = Task(id = "t1", title = "보고서 쓰기", subtasks = subtasks.toList()))

    private fun subtask(
        id: String,
        completedAt: String? = null,
        isDone: Boolean = completedAt != null,
    ) = Subtask(
        id = id,
        title = id,
        isDone = isDone,
        completedAt = completedAt?.let(Instant::parse),
    )
}
