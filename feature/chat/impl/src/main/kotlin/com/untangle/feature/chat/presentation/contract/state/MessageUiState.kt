package com.untangle.feature.chat.presentation.contract.state

import com.untangle.feature.chat.domain.model.Briefing
import com.untangle.feature.chat.domain.model.EventProposal
import com.untangle.feature.chat.domain.model.EventProposalType
import com.untangle.feature.chat.domain.model.EventRef
import com.untangle.feature.chat.domain.model.EventValues
import com.untangle.feature.chat.domain.model.ProposalChange
import com.untangle.feature.chat.domain.model.ProposalType
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.TaskProposal
import com.untangle.feature.chat.domain.model.toPlannedTimeOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * One item in the chat transcript(= `ChatContract.State.messages`). 저장 행의
 * payload라 각 종류의 `@SerialName`이 곧 저장 계약이다 — 기본 판별자는 클래스 전체 이름이라 패키지·클래스
 * 리네임이 저장된 행을 깨뜨린다.
 */
@Serializable
internal sealed interface MessageUiState {

    /**
     * AI bubble. [id]는 **결정적**(e.g. `"split_intro"`) — 저장 행을 고치는 키이자 입력창 안내를 가르는
     * 키다. 턴 결과 버블은 턴 스코프([resultId])이고 그 id가 카드 👍/신고 대상이다.
     */
    @Serializable
    @SerialName("ai")
    data class Ai(
        val id: String,
        val text: String,
        val sessionId: String? = null,
        val turnIndex: Int? = null,
        /**
         * 이 턴의 질문 묶음 — 있으면 [text]는 도입 문장이다. 기록이 묶음의 정본이라 다시 열어도 남는다.
         * 키가 없는 옛 행은 빈 목록으로 읽힌다. [questionSetId]는 제출이 묶음을 가리키는 서버 id다.
         */
        val questions: List<QuestionUiState> = emptyList(),
        val questionSetId: String? = null,
        /** 묶음을 받은 시각(epoch ms) — 24시간이 지나면 서버가 선택지를 만료한다. 키가 없는 옛 행은 만료를 따지지 않는다. */
        val receivedAt: Long? = null,
        /** 더 답할 수 없는 묶음(이미 답함·만료) — 패널이 읽기 전용이다. */
        val bundleClosed: Boolean = false,
        val briefing: BriefingUiState? = null,
    ) : MessageUiState

    @Serializable
    @SerialName("user")
    data class User(
        val text: String,
        val preset: String? = null,
        val arguments: List<String> = emptyList(),
    ) : MessageUiState

    @Serializable
    @SerialName("typing")
    data object Typing : MessageUiState

    /**
     * v4 제안 카드 하나 — [before]가 null이면 추가, [after]가 null이면 삭제 카드다. 추가 카드는 받는 즉시
     * 저장되어 결정이 든 채 착지한다. [decision]이 있으면 잠긴 카드다.
     */
    @Serializable
    @SerialName("proposal_card")
    data class ProposalCard(
        val id: String,
        val proposalId: String,
        /** 서버 `proposalType` wire 값. */
        val proposalType: String,
        val before: TaskUiState? = null,
        val beforeSubtasks: List<SubtaskUiState> = emptyList(),
        val after: TaskUiState? = null,
        val afterSubtasks: List<SubtaskUiState> = emptyList(),
        val decision: ProposalDecision? = null,
        val sessionId: String? = null,
        val turnIndex: Int? = null,
        /** 반영이 지운 행에 찍은 스탬프(삭제 카드는 대상, 변경 카드는 카드가 지운 하위 작업) — 되돌리기는 이 스탬프인 행만 되살린다. */
        val deletedAt: String? = null,
        /** 수락이 시트의 체크대로 완료로 돌린 하위 작업 — 되돌리기는 아직 완료인 이 행만 다시 연다. */
        val completedIds: List<String> = emptyList(),
    ) : MessageUiState {
        val change: ProposalChange
            get() = when {
                before == null -> ProposalChange.CREATED
                after == null -> ProposalChange.DELETED
                else -> ProposalChange.CHANGED
            }

        /** 스탬프 없이 반영된 옛 변경 카드는 지운 단계를 되살리지 못해 되돌리기를 열지 않는다. */
        val canUndo: Boolean
            get() = decision == ProposalDecision.APPLIED && (change != ProposalChange.CHANGED || deletedAt != null)
    }

    /**
     * AI의 일정 고치기·지우기 변경안 하나. [status]가 null이면 결정 전이다. [readOnly]면 카드 대신 바꿀 수 없다는 안내만 보인다.
     * 되돌리기·다시 보기·연필이 없다.
     */
    @Serializable
    @SerialName("event_proposal_card")
    data class EventProposalCard(
        val id: String,
        val proposalId: String,
        val proposalType: String,
        val eventId: Long,
        val originalStartMillis: Long,
        val seen: EventValuesUiState,
        val changes: EventValuesUiState = EventValuesUiState(),
        val status: EventCardStatus? = null,
        val failure: EventCardFailure? = null,
        val readOnly: Boolean = false,
        val sessionId: String? = null,
        val turnIndex: Int? = null,
    ) : MessageUiState {
        val isDelete: Boolean get() = proposalType == EventProposalType.DELETE_EVENT.wire
    }

    /** 중앙 시스템 라인(되돌리기 안내 등) — AI 발화가 아니라 👍/신고가 붙지 않는다. */
    @Serializable
    @SerialName("system")
    data class System(val text: String) : MessageUiState
}

/** [REJECTED]는 결정 전에 거절한 것, [UNDONE]은 반영한 뒤 되돌린 것이다 — 서버에는 둘 다 rejected로 간다. */
@Serializable
internal enum class ProposalDecision {
    @SerialName("applied")
    APPLIED,

    @SerialName("failed")
    FAILED,

    @SerialName("rejected")
    REJECTED,

    @SerialName("undone")
    UNDONE,
}

/** [APPLYING]은 쓰기 직전에 저장한다: 쓰는 중이 아닌데 이 상태면 쓰기 도중 앱이 닫혀 결과를 모른다. */
@Serializable
internal enum class EventCardStatus {
    @SerialName("applying")
    APPLYING,

    @SerialName("applied")
    APPLIED,

    @SerialName("skipped")
    SKIPPED,

    @SerialName("failed")
    FAILED,
}

@Serializable
internal enum class EventCardFailure {
    @SerialName("permission")
    PERMISSION,

    @SerialName("calendar_missing")
    CALENDAR_MISSING,

    @SerialName("event_missing")
    EVENT_MISSING,

    @SerialName("sync_off")
    SYNC_OFF,

    @SerialName("unknown")
    UNKNOWN,
}

/** 시각은 epoch 밀리초다. 저장 행 payload의 일부라 프로퍼티 이름이 곧 저장 계약이다. */
@Serializable
internal data class EventValuesUiState(
    val startMillis: Long? = null,
    val endMillis: Long? = null,
    val title: String? = null,
    val location: String? = null,
    val description: String? = null,
)

internal fun EventValues.toUiState() = EventValuesUiState(startMillis, endMillis, title, location, description)

internal fun EventValuesUiState.toDomain() = EventValues(startMillis, endMillis, title, location, description)

internal fun EventProposal.toCard(turnSeq: Int, sessionId: String, readOnly: Boolean) = MessageUiState.EventProposalCard(
    id = "proposal#$id",
    proposalId = id,
    proposalType = type.wire,
    eventId = target.eventId,
    originalStartMillis = target.originalStartMillis,
    seen = seen.toUiState(),
    changes = changes.toUiState(),
    readOnly = readOnly,
    sessionId = sessionId,
    turnIndex = turnSeq,
)

/** 모르는 [MessageUiState.EventProposalCard.proposalType]이면 null이다. */
internal fun MessageUiState.EventProposalCard.toProposal(): EventProposal? {
    val type = EventProposalType.entries.find { it.wire == proposalType } ?: return null
    return EventProposal(proposalId, type, EventRef(eventId, originalStartMillis), seen.toDomain(), changes.toDomain())
}

/** 표시·적용 모두 완료한 하위 작업을 뺀다 — 반영이 완료 상태를 바꾸지 않는다. */
internal fun TaskProposal.toCard(turnSeq: Int, sessionId: String, decision: ProposalDecision?) =
    MessageUiState.ProposalCard(
        id = "proposal#$id",
        proposalId = id,
        proposalType = type.wire,
        before = before?.toUiState(),
        beforeSubtasks = before?.subtasks.orEmpty().filterNot { it.isCompleted }.map { it.toUiState() },
        after = after?.toUiState(),
        afterSubtasks = after?.subtasks.orEmpty().filterNot { it.isCompleted }.map { it.toUiState() },
        decision = decision,
        sessionId = sessionId,
        turnIndex = turnSeq,
    )

/** 모르는 [MessageUiState.ProposalCard.proposalType]이면 null — 저장 행은 이 앱이 읽을 수 있던 카드만 담는다. */
internal fun MessageUiState.ProposalCard.toProposal(): TaskProposal? {
    val type = ProposalType.entries.find { it.wire == proposalType } ?: return null
    return TaskProposal(
        id = proposalId,
        type = type,
        change = change,
        before = before?.toTask()?.copy(subtasks = beforeSubtasks.map { Subtask(it.id, it.title) }),
        after = after?.toTask()?.copy(subtasks = afterSubtasks.map { Subtask(it.id, it.title) }),
        changes = emptyMap(),
    )
}

/** 질문 묶음의 질문 하나 — 저장 행 payload의 일부라 프로퍼티 이름이 곧 저장 계약이다. */
@Serializable
internal data class QuestionUiState(val id: Int, val text: String, val options: List<QuestionOptionUiState> = emptyList())

@Serializable
internal data class QuestionOptionUiState(val id: Int, val text: String)

/** 표시만 한다. 개수는 서버 값이라 목록 길이와 다를 수 있다. */
@Serializable
internal data class BriefingUiState(
    val date: String? = null,
    val plans: List<TaskUiState> = emptyList(),
    val todos: List<TaskUiState> = emptyList(),
    val planCount: Int = 0,
    val todoCount: Int = 0,
)

internal fun Briefing.toUiState(): BriefingUiState = BriefingUiState(
    date = date,
    plans = plans.filterNot { it.isCompleted }
        .sortedWith(compareBy(nullsFirst()) { it.plannedTime.toPlannedTimeOrNull() })
        .map { it.toUiState() },
    // 할 일 절은 날짜 없는 할 일만 보인다 — 계획 절에 든 항목이 함께 오면 두 번 보인다.
    todos = todos.filter { todo -> !todo.isCompleted && todo.plannedFor == null && plans.none { it.id == todo.id } }
        .map { it.toUiState() },
    planCount = planCount,
    todoCount = todoCount,
)

/** 저장 행 payload 형식 — 다른 앱 버전이 쓴 행도 읽도록 모르는 키는 버린다(없는 필드는 기본값). */
private val TRANSCRIPT_JSON = Json { ignoreUnknownKeys = true }

/** 사용자 발화·시스템 라인은 고치거나 지울 일이 없어 id가 비어 있다. */
internal fun MessageUiState.toStored(): StoredMessage = StoredMessage(
    messageId = when (this) {
        is MessageUiState.Ai -> id
        is MessageUiState.ProposalCard -> id
        is MessageUiState.EventProposalCard -> id
        is MessageUiState.User, is MessageUiState.System, MessageUiState.Typing -> ""
    },
    payload = TRANSCRIPT_JSON.encodeToString(MessageUiState.serializer(), this),
)

/**
 * 읽을 수 없는 행(모르는 종류·깨진 payload)은 null — 앱을 죽이지 않고 그 행만 건너뛴다.
 * 질문 id·객체 선택지 이전 형식의 묶음은 읽을 수 없고 서버 id가 없어 제출도 못 하므로, 묶음만 버리고 행은 남긴다.
 */
internal fun StoredRow.toUiState(): MessageUiState? = runCatching {
    val payload = message.payload
    runCatching { TRANSCRIPT_JSON.decodeFromString(MessageUiState.serializer(), payload) }.getOrElse {
        val withoutQuestions = JsonObject(TRANSCRIPT_JSON.parseToJsonElement(payload).jsonObject - "questions")
        TRANSCRIPT_JSON.decodeFromJsonElement(MessageUiState.serializer(), withoutQuestions)
    }
}.getOrNull()

internal const val TURN_RESULT_BASE = "turn"

/**
 * 결과 AI 버블의 **턴 스코프 id** = `"<base>#<turnSeq>"` — 결정적·턴 중 불변(👍 유지)·턴 간 상이
 * (고정이면 새 턴이 직전 턴의 👍를 물려받는다).
 */
internal fun resultId(base: String, turnSeq: Int): String = "$base#$turnSeq"

internal val MessageUiState.sessionId: String?
    get() = when (this) {
        is MessageUiState.Ai -> sessionId
        is MessageUiState.ProposalCard -> sessionId
        is MessageUiState.EventProposalCard -> sessionId
        else -> null
    }

internal val MessageUiState.turnIndex: Int?
    get() = when (this) {
        is MessageUiState.Ai -> turnIndex
        is MessageUiState.ProposalCard -> turnIndex
        is MessageUiState.EventProposalCard -> turnIndex
        else -> null
    }
