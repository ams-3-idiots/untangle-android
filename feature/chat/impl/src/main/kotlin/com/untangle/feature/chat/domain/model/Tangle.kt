package com.untangle.feature.chat.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/*
 * 새 탱글(`/api/v2/tangle/*`) 응답의 카드·질문 모델. 정본은 AI 저장소 `docs/tangle/server-contract.md` §2다.
 * wire 키(snake_case)를 `@SerialName`으로 그대로 받고, 같은 형태로 전사 행에도 저장한다 — 이름을 바꾸면
 * wire와 저장 계약이 함께 바뀐다. 서버가 null을 줄 수 있는 칸은 전부 nullable + 기본값이다.
 */

internal const val TANGLE_TODO = "todo"
internal const val TANGLE_PLAN = "plan"

@Serializable
internal data class TangleSubtask(
    val id: String? = null,
    val title: String? = null,
    @SerialName("is_completed") val isCompleted: Boolean? = null,
)

/** 카드·브리핑의 항목 표현. 할 일은 [date]·[time]·[reminderMinutesBefore]가 null이다. */
@Serializable
internal data class TangleItem(
    val id: String? = null,
    val category: String? = null,
    val title: String? = null,
    @SerialName("is_completed") val isCompleted: Boolean? = null,
    @SerialName("estimated_minutes") val estimatedMinutes: Int? = null,
    val memo: String? = null,
    val date: String? = null,
    val time: String? = null,
    @SerialName("reminder_minutes_before") val reminderMinutesBefore: Int? = null,
    val subtasks: List<TangleSubtask>? = null,
) {
    val isPlan: Boolean get() = category == TANGLE_PLAN
}

@Serializable
internal data class TangleFieldChange(
    val field: String? = null,
    val value: JsonElement? = null,
)

@Serializable
internal data class TangleSubtaskSpec(
    @SerialName("subtask_id") val subtaskId: String? = null,
    val title: String? = null,
)

/**
 * 적용 연산 하나. 종류마다 쓰는 칸만 다르고 [op]가 가른다 — 모르는 종류를 다형 판별자로 받으면 응답 전체의
 * 역직렬화가 깨지므로 납작한 한 클래스로 받는다.
 */
@Serializable
internal data class TangleOperation(
    val op: String? = null,
    val item: TangleItem? = null,
    val category: String? = null,
    val date: String? = null,
    val time: String? = null,
    @SerialName("reminder_minutes_before") val reminderMinutesBefore: Int? = null,
    val changes: List<TangleFieldChange>? = null,
    val subtasks: List<TangleSubtaskSpec>? = null,
)

@Serializable
internal data class TangleProposalContent(
    val before: TangleItem? = null,
    val after: TangleItem? = null,
    val operations: List<TangleOperation>? = null,
)

/** [proposalType]은 `create_todo`·`update_plan`·`move_todo_to_plan` 같은 8종이다. */
@Serializable
internal data class TangleProposal(
    @SerialName("proposal_id") val proposalId: String,
    @SerialName("proposal_type") val proposalType: String? = null,
    @SerialName("target_item_id") val targetItemId: String? = null,
    val content: TangleProposalContent? = null,
)

@Serializable
internal data class TangleOption(
    @SerialName("option_id") val optionId: String,
    val text: String? = null,
    @SerialName("item_id") val itemId: String? = null,
)

@Serializable
internal data class TangleQuestion(
    @SerialName("question_id") val questionId: String,
    val text: String? = null,
    val options: List<TangleOption>? = null,
)

/** 질문 하나의 답 — 선택지([optionId])와 직접 적은 글([text]) 중 하나만 값이 있다. 건너뛰기는 `text = "건너뜀"`. */
@Serializable
internal data class TangleAnswer(
    @SerialName("option_id") val optionId: String? = null,
    val text: String? = null,
)

@Serializable
internal data class TangleBriefing(
    val type: String? = null,
    val date: String? = null,
    val plans: List<TangleItem>? = null,
    val todos: List<TangleItem>? = null,
    @SerialName("plan_count") val planCount: Int? = null,
    @SerialName("todo_count") val todoCount: Int? = null,
)

/** 한 턴의 응답 — 말풍선 두 개(답변·제안 안내)와 질문 묶음 또는 제안 카드, 정보 카드. */
internal data class TangleTurn(
    val responseId: String,
    val answerText: String?,
    val askText: String?,
    val questions: List<TangleQuestion>,
    val proposals: List<TangleProposal>,
    val briefing: TangleBriefing?,
)

internal data class TangleTarget(val category: String, val id: String)

/** 채팅 입력 — 새 메시지 또는 직전 질문 묶음의 답. */
internal sealed interface TangleInput {
    data class Text(val text: String) : TangleInput
    data class Answers(val answers: Map<String, TangleAnswer>) : TangleInput
}

internal data class TangleProgress(val stage: String?, val label: String?, val step: Int?)

/** 제안 수락의 결과. 실패 코드는 동기화의 `apply_error_code`로 그대로 간다. */
internal sealed interface TangleApplyResult {
    data class Applied(val itemId: String, val deleted: Boolean) : TangleApplyResult
    data class Failed(val code: String) : TangleApplyResult
}

internal const val TANGLE_SKIP_ANSWER = "건너뜀"
