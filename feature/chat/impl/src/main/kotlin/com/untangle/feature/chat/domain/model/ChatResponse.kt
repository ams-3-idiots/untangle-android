package com.untangle.feature.chat.domain.model

internal enum class ChatResponseType(val wire: String) {
    CHAT("chat"), QUESTION("question"), TASKS("tasks"), PROPOSAL("proposal"), UNKNOWN("unknown"),
}

internal sealed interface ChatResponse {

    val responseType: ChatResponseType

    val briefing: Briefing?

    /**
     * [questions]가 있으면 [message]는 도입 문장이고 [options]는 비어 있다(질문 묶음).
     * [questionSetId]와 [questions]는 함께 있거나 함께 없다 — 제출이 이 id로 묶음을 가리킨다.
     */
    data class Chat(
        val message: String,
        val options: List<String>,
        val questions: List<Question> = emptyList(),
        val questionSetId: String? = null,
        override val briefing: Briefing? = null,
    ) : ChatResponse {
        override val responseType: ChatResponseType = ChatResponseType.CHAT
    }

    /** [tasks]는 이 턴이 반영할 항목들(순서 = 실행 순서) — 여기 없는 항목은 손대지 않는다. */
    data class Tasks(
        val outcome: TurnOutcome,
        val message: String,
        val options: List<String>,
        val tasks: List<Task>,
        /** 항목·하위 단계 id → 이 턴이 만든/고친 것. 없는 id는 unchanged. 화면 변경 표시 전용이라 Room에 저장하지 않는다. */
        val changes: Map<String, ChangeType>,
        override val briefing: Briefing? = null,
    ) : ChatResponse {
        override val responseType: ChatResponseType = ChatResponseType.TASKS
    }

    /** 기기에 아무것도 반영하지 않는다 — 카드마다 사용자가 수락할 때만 반영한다. 읽을 수 있는 카드가 없으면 [proposals]가 빈다. */
    data class Proposal(
        val message: String,
        val proposals: List<TaskProposal>,
        override val briefing: Briefing? = null,
    ) : ChatResponse {
        override val responseType: ChatResponseType = ChatResponseType.PROPOSAL
    }

    data class Unknown(
        val message: String,
        override val responseType: ChatResponseType = ChatResponseType.UNKNOWN,
        override val briefing: Briefing? = null,
    ) : ChatResponse
}

/**
 * [before]는 [ProposalChange.CREATED]에서, [after]는 [ProposalChange.DELETED]에서 null이다.
 * [changes]는 [after]의 항목·하위 작업 중 새로 생기거나 바뀐 것 — 카드 강조 표시용이다.
 */
internal data class TaskProposal(
    val id: String,
    val type: ProposalType,
    val change: ProposalChange,
    val before: Task?,
    val after: Task?,
    val changes: Map<String, ChangeType>,
)

/** [change]는 이 종류가 낼 수 있는 유일한 변경이다 — 어긋난 조합은 매퍼가 버린다. */
internal enum class ProposalType(val wire: String, val change: ProposalChange) {
    CREATE_TODO("create_todo", ProposalChange.CREATED),
    UPDATE_TODO("update_todo", ProposalChange.CHANGED),
    DELETE_TODO("delete_todo", ProposalChange.DELETED),
    MOVE_TODO_TO_PLAN("move_todo_to_plan", ProposalChange.CHANGED),
    CREATE_PLAN("create_plan", ProposalChange.CREATED),
    UPDATE_PLAN("update_plan", ProposalChange.CHANGED),
    DELETE_PLAN("delete_plan", ProposalChange.DELETED),
    MOVE_PLAN_TO_TODO("move_plan_to_todo", ProposalChange.CHANGED),
}

internal enum class ProposalChange { CREATED, CHANGED, DELETED }

internal sealed interface ProposalResult {
    val proposalId: String

    /** [appliedItemId]는 반영한 상위 항목 id(생성이면 앱이 발급한 id). */
    data class Applied(override val proposalId: String, val appliedItemId: String) : ProposalResult

    data class Failed(override val proposalId: String, val errorCode: String) : ProposalResult

    data class Rejected(override val proposalId: String) : ProposalResult
}

internal data class ProposalApplication(
    val result: ProposalResult,
    val created: List<CreatedTask> = emptyList(),
    val deletedAt: String? = null,
)

/** [date]는 `YYYY-MM-DD`(형식이 아니면 null). 개수가 없으면 목록 길이다. */
internal data class Briefing(
    val date: String?,
    val plans: List<Task>,
    val todos: List<Task>,
    val planCount: Int,
    val todoCount: Int,
)

/** 질문 묶음의 질문 하나. 질문·선택지 순서는 응답 그대로고, id는 제출이 원문을 가리키는 값이다. */
internal data class Question(val id: Int, val text: String, val options: List<QuestionOption>)

internal data class QuestionOption(val id: Int, val text: String)

/** 묶음 제출의 답 — 묶음의 질문마다 정확히 하나. */
internal sealed interface QuestionAnswer {
    val questionId: Int

    data class Choice(override val questionId: Int, val optionId: Int) : QuestionAnswer

    data class Text(override val questionId: Int, val text: String) : QuestionAnswer

    data class Skip(override val questionId: Int) : QuestionAnswer
}

internal enum class TurnOutcome { DUMPED, SPLIT, UPDATED, UNKNOWN }

/**
 * 이 턴이 **기기에 반영할** 항목. AI가 새로 제안한 것은 사용자가 카드에서 저장하기 전까지 기기에
 * 없다 — dumped·updated는 고친 것(CHANGED)만 조용히 반영하고(updated는 카드가 없다), splited는
 * 부모·하위 단계가 전부 카드의 초안이라 아무것도 반영하지 않는다. 나머지 outcome은 받은 그대로 반영한다.
 */
internal fun ChatResponse.Tasks.appliedTasks(): List<Task> = when (outcome) {
    TurnOutcome.DUMPED, TurnOutcome.UPDATED -> tasks.filter { changes[it.id] == ChangeType.CHANGED }
    TurnOutcome.SPLIT -> emptyList()
    TurnOutcome.UNKNOWN -> tasks
}

/** "바뀌지 않음"은 [ChatResponse.Tasks.changes]에 키가 없는 것으로 표현한다. */
internal enum class ChangeType { CREATED, CHANGED }

internal data class Task(
    val id: String,
    val title: String,
    val description: String = "",
    val remindAt: String? = null,
    val estimatedMinutes: Int? = null,
    val plannedFor: String? = null,
    val plannedTime: String? = null,
    val subtasks: List<Subtask> = emptyList(),
    // 응답에서만 true다 — 기존 항목의 일정을 지워 투두리스트로 옮긴다(응답의 null 날짜는 "그대로"라 따로 받는다).
    val scheduleCleared: Boolean = false,
    // 응답의 표시용 값이다 — 반영은 완료 상태를 바꾸지 않는다.
    val isCompleted: Boolean = false,
)

internal data class Subtask(val id: String, val title: String, val isCompleted: Boolean = false)
