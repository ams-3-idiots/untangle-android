package com.untangle.feature.chat.data.remote.dto

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.Question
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

    @Test
    fun `questions keep their order and options`() {
        val turn = chatTurn(
            questions = listOf(
                QuestionDto("이사 날짜는 정해졌어요?", listOf("다음 달 초예요", "아직 안 정했어요")),
                QuestionDto("논문 마감은 언제예요?", listOf("이번 주", "다음 주")),
            ),
        )

        assertThat(turn.message).isEqualTo("몇 가지만 물어볼게요.")
        assertThat(turn.questions).containsExactly(
            Question("이사 날짜는 정해졌어요?", listOf("다음 달 초예요", "아직 안 정했어요")),
            Question("논문 마감은 언제예요?", listOf("이번 주", "다음 주")),
        ).inOrder()
    }

    @Test
    fun `questions drop the top-level options`() {
        val turn = chatTurn(options = listOf("a"), questions = listOf(QuestionDto("q", listOf("b"))))

        assertThat(turn.options).isEmpty()
        assertThat(turn.questions).containsExactly(Question("q", listOf("b")))
    }

    @Test
    fun `absent or empty questions keep the top-level options`() {
        listOf(null, emptyList<QuestionDto>()).forEach { questions ->
            val turn = chatTurn(options = listOf("a"), questions = questions)

            assertThat(turn.options).containsExactly("a")
            assertThat(turn.questions).isEmpty()
        }
    }

    @Test
    fun `a question without text is dropped alone`() {
        val turn = chatTurn(questions = listOf(QuestionDto(" "), QuestionDto("q")))

        assertThat(turn.questions).containsExactly(Question("q", emptyList()))
    }

    private fun chatTurn(options: List<String>? = null, questions: List<QuestionDto>?): ChatTurn.Chat =
        ChatTurnResponse(type = "chat", message = "몇 가지만 물어볼게요.", options = options, questions = questions)
            .toChatTurn() as ChatTurn.Chat

    private fun tasksTurn(task: TaskDto, outcome: String = "dumped"): ChatTurn.Tasks =
        ChatTurnResponse(type = "tasks", outcome = outcome, message = "m", tasks = listOf(task)).toChatTurn()
            as ChatTurn.Tasks
}
