package com.untangle.feature.chat.data.remote.dto

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.domain.model.ChatTurn
import org.junit.Test

class ChatDtoMappersTest {

    @Test
    fun `planned date and time are kept as received`() {
        val task = tasksTurn(TaskDto(title = "t", plannedFor = "2026-10-09", plannedTime = "15:00")).tasks.single()

        assertThat(task.plannedFor).isEqualTo("2026-10-09")
        assertThat(task.plannedTime).isEqualTo("15:00")
    }

    @Test
    fun `missing planned fields stay null`() {
        val task = tasksTurn(TaskDto(title = "t")).tasks.single()

        assertThat(task.plannedFor).isNull()
        assertThat(task.plannedTime).isNull()
    }

    @Test
    fun `malformed planned date becomes null`() {
        listOf("2026-10-9", "2026-02-30", "10/09/2026", "").forEach { bad ->
            val task = tasksTurn(TaskDto(title = "t", plannedFor = bad, plannedTime = "15:00")).tasks.single()

            assertThat(task.plannedFor).isNull()
            assertThat(task.plannedTime).isEqualTo("15:00")
        }
    }

    @Test
    fun `malformed planned time becomes null`() {
        listOf("24:00", "9:30", "15:00:00", "25:61", "").forEach { bad ->
            val task = tasksTurn(TaskDto(title = "t", plannedFor = "2026-10-09", plannedTime = bad)).tasks.single()

            assertThat(task.plannedFor).isEqualTo("2026-10-09")
            assertThat(task.plannedTime).isNull()
        }
    }

    private fun tasksTurn(task: TaskDto): ChatTurn.Tasks =
        ChatTurnResponse(type = "tasks", outcome = "dumped", message = "m", tasks = listOf(task)).toChatTurn()
            as ChatTurn.Tasks
}
