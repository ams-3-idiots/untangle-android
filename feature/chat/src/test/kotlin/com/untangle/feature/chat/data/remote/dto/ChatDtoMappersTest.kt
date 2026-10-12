package com.untangle.feature.chat.data.remote.dto

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TurnOutcome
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

    @Test
    fun `request carries the planned date and time`() {
        val dto = Task(id = "t", title = "t", plannedFor = "2026-10-09", plannedTime = "15:00").toRequestDto()

        assertThat(dto.plannedFor).isEqualTo("2026-10-09")
        assertThat(dto.plannedTime).isEqualTo("15:00")
    }

    @Test
    fun `request leaves absent planned fields null`() {
        val dto = Task(id = "t", title = "t").toRequestDto()

        assertThat(dto.plannedFor).isNull()
        assertThat(dto.plannedTime).isNull()
    }

    @Test
    fun `updated outcome maps to UPDATED`() {
        val turn = tasksTurn(TaskDto(title = "t"), outcome = "updated")

        assertThat(turn.outcome).isEqualTo(TurnOutcome.UPDATED)
    }

    @Test
    fun `changed and the legacy edited both record CHANGED`() {
        listOf("changed", "Changed", "edited", "Edited").forEach { wire ->
            val turn = tasksTurn(TaskDto(id = "a", title = "t", changeType = wire))

            assertThat(turn.changes).containsExactly("a", ChangeType.CHANGED)
        }
    }

    @Test
    fun `unchanged is not recorded in changes`() {
        val turn = tasksTurn(TaskDto(id = "a", title = "t", changeType = "unchanged"))

        assertThat(turn.changes).isEmpty()
    }

    private fun tasksTurn(task: TaskDto, outcome: String = "dumped"): ChatTurn.Tasks =
        ChatTurnResponse(type = "tasks", outcome = outcome, message = "m", tasks = listOf(task)).toChatTurn()
            as ChatTurn.Tasks
}
