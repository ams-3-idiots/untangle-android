package com.untangle.feature.chat.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.data.remote.dto.AnswerRequestDto
import com.untangle.feature.chat.data.remote.dto.ChatResponseDto
import com.untangle.feature.chat.data.remote.dto.ProposalDto
import com.untangle.feature.chat.data.remote.dto.ProposalResultRequestDto
import com.untangle.feature.chat.data.remote.dto.QuestionDto
import com.untangle.feature.chat.data.remote.dto.QuestionOptionDto
import com.untangle.feature.chat.data.remote.dto.TaskDto
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatResponseType
import com.untangle.feature.chat.domain.model.ChatResponse
import com.untangle.feature.chat.domain.model.EventProposal
import com.untangle.feature.chat.domain.model.EventProposalType
import com.untangle.feature.chat.domain.model.EventRef
import com.untangle.feature.chat.domain.model.EventValues
import com.untangle.feature.chat.domain.model.ProposalChange
import com.untangle.feature.chat.domain.model.ProposalResult
import com.untangle.feature.chat.domain.model.ProposalType
import com.untangle.feature.chat.domain.model.Question
import com.untangle.feature.chat.domain.model.QuestionAnswer
import com.untangle.feature.chat.domain.model.QuestionOption
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TaskProposal
import kotlinx.serialization.json.Json
import org.junit.Test

class ChatDtoMappersTest {

    @Test
    fun `planned date and time are kept as received`() {
        val task = createdTask(TaskDto(title = "t", plannedFor = "2026-10-09", plannedTime = "15:00"))

        assertThat(task.plannedFor).isEqualTo("2026-10-09")
        assertThat(task.plannedTime).isEqualTo("15:00")
    }

    @Test
    fun `missing planned fields stay null`() {
        val task = createdTask(TaskDto(title = "t"))

        assertThat(task.plannedFor).isNull()
        assertThat(task.plannedTime).isNull()
    }

    @Test
    fun `malformed planned date becomes null`() {
        listOf("2026-10-9", "2026-02-30", "10/09/2026", "").forEach { bad ->
            val task = createdTask(TaskDto(title = "t", plannedFor = bad, plannedTime = "15:00"))

            assertThat(task.plannedFor).isNull()
            assertThat(task.plannedTime).isEqualTo("15:00")
        }
    }

    @Test
    fun `malformed planned time becomes null`() {
        listOf("24:00", "9:30", "15:00:00", "25:61", "").forEach { bad ->
            val task = createdTask(TaskDto(title = "t", plannedFor = "2026-10-09", plannedTime = bad))

            assertThat(task.plannedFor).isEqualTo("2026-10-09")
            assertThat(task.plannedTime).isNull()
        }
    }

    @Test
    fun `changed and the legacy edited both record CHANGED`() {
        listOf("changed", "Changed", "edited", "Edited").forEach { wire ->
            val turn = createdProposal(TaskDto(id = "a", title = "t", changeType = wire))

            assertThat(turn.changes).containsExactly("a", ChangeType.CHANGED)
        }
    }

    @Test
    fun `unchanged is not recorded in changes`() {
        val turn = createdProposal(TaskDto(id = "a", title = "t", changeType = "unchanged"))

        assertThat(turn.changes).isEmpty()
    }

    @Test
    fun `questions keep their ids order and options with the set id`() {
        val turn = chatTurn(
            questions = listOf(
                QuestionDto(1, "이사 날짜는 정해졌어요?", listOf(QuestionOptionDto(1, "다음 달 초예요"), QuestionOptionDto(2, "아직 안 정했어요"))),
                QuestionDto(2, "논문 마감은 언제예요?", null),
            ),
        )

        assertThat(turn.message).isEqualTo("몇 가지만 물어볼게요.")
        assertThat(turn.questionSetId).isEqualTo("set-1")
        assertThat(turn.questions).containsExactly(
            Question(1, "이사 날짜는 정해졌어요?", listOf(QuestionOption(1, "다음 달 초예요"), QuestionOption(2, "아직 안 정했어요"))),
            Question(2, "논문 마감은 언제예요?", emptyList()),
        ).inOrder()
    }

    @Test
    fun `questions drop the top-level options`() {
        val turn = chatTurn(options = listOf("a"), questions = listOf(QuestionDto(1, "q", listOf(QuestionOptionDto(1, "b")))))

        assertThat(turn.options).isEmpty()
        assertThat(turn.questions).containsExactly(Question(1, "q", listOf(QuestionOption(1, "b"))))
    }

    @Test
    fun `absent or empty questions keep the top-level options`() {
        listOf(null, emptyList<QuestionDto>()).forEach { questions ->
            val turn = chatTurn(options = listOf("a"), questions = questions)

            assertThat(turn.options).containsExactly("a")
            assertThat(turn.questions).isEmpty()
            assertThat(turn.questionSetId).isNull()
        }
    }

    @Test
    fun `one question without an id or text drops the whole bundle`() {
        listOf(QuestionDto(null, "q"), QuestionDto(2, " ")).forEach { broken ->
            val turn = chatTurn(questions = listOf(QuestionDto(1, "ok"), broken))

            assertThat(turn.questions).isEmpty()
            assertThat(turn.questionSetId).isNull()
        }
    }

    @Test
    fun `a bundle without an intro is still a bundle but a plain blank chat is not`() {
        val bundle = decode("""{"type":"chat","message":"","questionSetId":"set-1","questions":[{"id":1,"text":"q"}]}""")
        val plain = decode("""{"type":"chat","message":" "}""")

        assertThat(bundle).isEqualTo(ChatResponse.Chat("", emptyList(), listOf(Question(1, "q", emptyList())), "set-1"))
        assertThat(plain).isInstanceOf(ChatResponse.Unknown::class.java)
    }

    @Test
    fun `questions without a set id are not a bundle`() {
        val turn = chatTurn(questions = listOf(QuestionDto(1, "q")), questionSetId = null)

        assertThat(turn.questions).isEmpty()
    }

    @Test
    fun `an option without an id or text is dropped alone`() {
        val turn = chatTurn(
            questions = listOf(QuestionDto(1, "q", listOf(QuestionOptionDto(null, "a"), QuestionOptionDto(2, " "), QuestionOptionDto(3, "c")))),
        )

        assertThat(turn.questions.single().options).containsExactly(QuestionOption(3, "c"))
    }

    @Test
    fun `answers map to the three wire shapes`() {
        assertThat(QuestionAnswer.Choice(1, 2).toRequestDto()).isEqualTo(AnswerRequestDto(1, "choice", optionId = 2))
        assertThat(QuestionAnswer.Text(2, "연구계획서").toRequestDto()).isEqualTo(AnswerRequestDto(2, "text", text = "연구계획서"))
        assertThat(QuestionAnswer.Skip(3).toRequestDto()).isEqualTo(AnswerRequestDto(3, "skip"))
    }

    @Test
    fun `created proposal issues ids for the new item and its subtasks`() {
        val turn = decode(
            """{"type":"proposal","message":"이건 어때?","options":[],"briefing":null,"proposals":[
              {"proposalId":"p-1","proposalType":"create_todo","changeType":"created","before":null,
               "after":{"id":null,"title":"보고서 초안","changeType":"created","plannedFor":"2026-10-25","plannedTime":"10:00",
                        "subtasks":[{"id":null,"title":"목차 잡기","changeType":"created","isCompleted":false}]}}]}""",
        ) as ChatResponse.Proposal

        val card = turn.proposals.single()
        assertThat(card.id).isEqualTo("p-1")
        assertThat(card.type).isEqualTo(ProposalType.CREATE_TODO)
        assertThat(card.change).isEqualTo(ProposalChange.CREATED)
        assertThat(card.before).isNull()
        val after = requireNotNull(card.after)
        assertThat(after.id).isNotEmpty()
        assertThat(after.plannedFor).isEqualTo("2026-10-25")
        val subtask = after.subtasks.single()
        assertThat(subtask.id).isNotEmpty()
        assertThat(card.changes).containsExactly(after.id, ChangeType.CREATED, subtask.id, ChangeType.CREATED)
    }

    @Test
    fun `changed proposal keeps both sides and marks only the changed subtasks`() {
        val turn = decode(
            """{"type":"proposal","message":"쪼개 볼게","proposals":[
              {"proposalId":"p-2","proposalType":"update_todo","changeType":"changed",
               "before":{"id":"t-1","title":"보고서","changeType":"unchanged","subtasks":[
                 {"id":"s-1","title":"자료","changeType":"unchanged","isCompleted":false},
                 {"id":"s-2","title":"끝난 일","changeType":"unchanged","isCompleted":true}]},
               "after":{"id":"t-1","title":"보고서","changeType":"changed","subtasks":[
                 {"id":"s-1","title":"자료 모으기","changeType":"changed","isCompleted":false},
                 {"id":"s-2","title":"끝난 일","changeType":"unchanged","isCompleted":true},
                 {"id":null,"title":"초안 쓰기","changeType":"created","isCompleted":false}]}}]}""",
        ) as ChatResponse.Proposal

        val card = turn.proposals.single()
        val before = requireNotNull(card.before)
        val after = requireNotNull(card.after)
        assertThat(before.subtasks.map { it.isCompleted }).containsExactly(false, true).inOrder()
        assertThat(after.subtasks.map { it.isCompleted }).containsExactly(false, true, false).inOrder()
        val newId = after.subtasks[2].id
        assertThat(card.changes).containsExactly("t-1", ChangeType.CHANGED, "s-1", ChangeType.CHANGED, newId, ChangeType.CREATED)
    }

    @Test
    fun `deleted proposal carries only the item to delete`() {
        val turn = decode(
            """{"type":"proposal","message":"지울까?","proposals":[
              {"proposalId":"p-3","proposalType":"delete_plan","changeType":"deleted",
               "before":{"id":"t-1","title":"회의","plannedFor":"2026-10-24","isCompleted":true},"after":null}]}""",
        ) as ChatResponse.Proposal

        val card = turn.proposals.single()
        assertThat(card.change).isEqualTo(ProposalChange.DELETED)
        assertThat(card.before?.id).isEqualTo("t-1")
        assertThat(card.before?.isCompleted).isTrue()
        assertThat(card.after).isNull()
    }

    @Test
    fun `unreadable proposals are dropped one by one`() {
        val item = """{"id":"t-1","title":"보고서"}"""
        val turn = decode(
            """{"type":"proposal","message":"골라 봐","proposals":[
              {"proposalId":"p-ok","proposalType":"delete_todo","changeType":"deleted","before":$item},
              {"proposalId":"p-type","proposalType":"archive_todo","changeType":"deleted","before":$item},
              {"proposalId":"p-change","proposalType":"delete_todo","changeType":"archived","before":$item},
              {"proposalId":"p-mix","proposalType":"create_todo","changeType":"deleted","before":$item},
              {"proposalType":"delete_todo","changeType":"deleted","before":$item},
              {"proposalId":"p-side","proposalType":"update_todo","changeType":"changed","before":$item,"after":null},
              {"proposalId":"p-target","proposalType":"update_todo","changeType":"changed","before":$item,"after":{"id":"t-2","title":"보고서"}},
              {"proposalId":"p-new","proposalType":"delete_todo","changeType":"deleted","before":{"id":null,"title":"보고서"}}]}""",
        ) as ChatResponse.Proposal

        assertThat(turn.proposals.map { it.id }).containsExactly("p-ok")
        assertThat(turn.message).isEqualTo("골라 봐")
    }

    @Test
    fun `briefing is read on chat and proposal turns`() {
        val briefing = """{"date":"2026-10-24","plans":[{"id":"t-1","title":"회의","plannedFor":"2026-10-24","plannedTime":"10:00"}],
            "todos":[{"id":"t-2","title":"장보기","isCompleted":true}],"planCount":3,"todoCount":1}"""

        val chat = decode("""{"type":"chat","message":"좋은 아침","options":[],"briefing":$briefing}""")
        val proposal = decode("""{"type":"proposal","message":"이건 어때?","proposals":[],"briefing":$briefing}""")

        listOf(chat, proposal).forEach { turn ->
            val read = requireNotNull(turn.briefing)
            assertThat(read.date).isEqualTo("2026-10-24")
            assertThat(read.plans.single().plannedTime).isEqualTo("10:00")
            assertThat(read.todos.single().isCompleted).isTrue()
            assertThat(read.planCount).isEqualTo(3)
            assertThat(read.todoCount).isEqualTo(1)
        }
        assertThat(chat).isInstanceOf(ChatResponse.Chat::class.java)
    }

    @Test
    fun `null briefing stays null and missing counts fall back to the list size`() {
        assertThat(decode("""{"type":"chat","message":"응","briefing":null}""").briefing).isNull()
        val read = requireNotNull(decode("""{"type":"chat","message":"응","briefing":{"date":"오늘","todos":[{"id":"t-1","title":"a"}]}}""").briefing)
        assertThat(read.date).isNull()
        assertThat(read.todoCount).isEqualTo(1)
        assertThat(read.planCount).isEqualTo(0)
    }

    @Test
    fun `unknown type keeps its message and briefing`() {
        val turn = decode("""{"type":"poll","message":"새 기능","briefing":{"date":"2026-10-24"}}""")

        assertThat(turn).isInstanceOf(ChatResponse.Unknown::class.java)
        assertThat(turn.responseType).isEqualTo(ChatResponseType.UNKNOWN)
        assertThat(turn.briefing?.date).isEqualTo("2026-10-24")
    }

    @Test
    fun `proposal results carry only the keys of their case`() {
        assertThat(ProposalResult.Applied("p-1", "t-1").toRequestDto())
            .isEqualTo(ProposalResultRequestDto("p-1", "accepted", applyStatus = "applied", appliedItemId = "t-1"))
        assertThat(ProposalResult.Failed("p-2", "target_not_found").toRequestDto())
            .isEqualTo(ProposalResultRequestDto("p-2", "accepted", applyStatus = "failed", applyErrorCode = "target_not_found"))
        assertThat(ProposalResult.Rejected("p-3").toRequestDto()).isEqualTo(ProposalResultRequestDto("p-3", "rejected"))
        assertThat(ProposalResult.EventApplied("p-4", EventRef(10, 1_000)).toRequestDto()).isEqualTo(
            ProposalResultRequestDto("p-4", "accepted", applyStatus = "applied", appliedEventId = 10, appliedOriginalStart = 1_000),
        )
    }

    @Test
    fun `event proposals become event cards and other kinds are dropped`() {
        val seen = """{"start":1000,"end":2000,"title":"회의","location":"3층"}"""
        val turn = decode(
            """{"type":"proposal","message":"옮길까요?","proposals":[
              {"proposalId":"e-1","proposalType":"update_event","eventId":10,"originalStart":1000,"seen":$seen,"changes":{"start":3000,"end":4000}},
              {"proposalId":"e-2","proposalType":"delete_event","eventId":11,"originalStart":5000,"seen":$seen},
              {"proposalId":"e-3","proposalType":"create_event","eventId":12,"originalStart":5000,"seen":$seen,"changes":{"title":"새"}},
              {"proposalId":"e-4","proposalType":"move_event","eventId":13,"originalStart":5000,"seen":$seen,"changes":{"title":"새"}},
              {"proposalId":"e-5","proposalType":"update_event","eventId":14,"originalStart":5000,"seen":$seen,"changes":{}},
              {"proposalId":"e-6","proposalType":"update_event","originalStart":5000,"seen":$seen,"changes":{"title":"새"}},
              {"proposalId":"e-7","proposalType":"update_event","eventId":15,"originalStart":5000,"seen":{"title":"회의"},"changes":{"title":"새"}}]}""",
        ) as ChatResponse.Proposal

        assertThat(turn.proposals).isEmpty()
        val values = EventValues(1_000, 2_000, "회의", "3층")
        assertThat(turn.events).containsExactly(
            EventProposal("e-1", EventProposalType.UPDATE_EVENT, EventRef(10, 1_000), values, EventValues(startMillis = 3_000, endMillis = 4_000)),
            EventProposal("e-2", EventProposalType.DELETE_EVENT, EventRef(11, 5_000), values, EventValues()),
        ).inOrder()
    }

    private fun decode(json: String): ChatResponse = WIRE_JSON.decodeFromString(ChatResponseDto.serializer(), json).toChatResponse()

    private fun chatTurn(
        options: List<String>? = null,
        questions: List<QuestionDto>?,
        questionSetId: String? = "set-1",
    ): ChatResponse.Chat = ChatResponseDto(
        type = "chat",
        message = "몇 가지만 물어볼게요.",
        options = options,
        questionSetId = questionSetId,
        questions = questions,
    ).toChatResponse() as ChatResponse.Chat

    private fun createdTask(task: TaskDto): Task = checkNotNull(createdProposal(task).after)

    private fun createdProposal(task: TaskDto): TaskProposal = (
        ChatResponseDto(
            type = "proposal",
            message = "m",
            proposals = listOf(ProposalDto(proposalId = "p", proposalType = "create_todo", changeType = "created", after = task)),
        ).toChatResponse() as ChatResponse.Proposal
        ).proposals.single()
}

// core:network가 응답에 쓰는 설정과 같다.
private val WIRE_JSON = Json { ignoreUnknownKeys = true }
