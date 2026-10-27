package com.untangle.feature.chat.presentation.contract.state

import com.untangle.feature.chat.domain.model.Briefing
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatResponse
import com.untangle.feature.chat.domain.model.ProposalChange
import com.untangle.feature.chat.domain.model.ProposalType
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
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
     * dumped 턴이 **새로 만든** 항목 카드 — 여기 있는 동안은 기기에 없다(체크한 것만 [saved]로 넘어간다).
     * 저장 뒤에도 전사에 남아 무엇을 담았는지 되짚을 수 있다.
     */
    @Serializable
    @SerialName("dump_card")
    data class DumpCard(
        val id: String,
        val items: List<TaskUiState>,
        val checked: Set<String>,
        val saved: Boolean = false,
        /** 카드를 만든 턴의 서버 세션 — 저장의 출처다. 그 세션이 만료된 뒤에도 초안은 이 값으로 저장된다. */
        val sessionId: String? = null,
        val turnIndex: Int? = null,
    ) : MessageUiState

    /**
     * splited 턴의 부모 카드 — 여기 있는 동안은 기기에 없다(「할 일 수정」 시트가 [parent]·[subtasks]를
     * 고치고 [저장하기]가 반영한다). [saved]·[superseded]로 잠긴 카드는 남아 무엇을 저장했는지·무엇을
     * 다시 쪼갰는지 되짚을 수 있다.
     */
    @Serializable
    @SerialName("split_card")
    data class SplitCard(
        val id: String,
        val parent: TaskUiState,
        val subtasks: List<SubtaskUiState>,
        val saved: Boolean = false,
        /** [더 쪼개기]를 누른 카드 — 새 카드가 뒤에 붙고 이 카드는 저장·수정·[더 쪼개기]가 막힌다. */
        val superseded: Boolean = false,
        val sessionId: String? = null,
        /**
         * 이미 할 일 목록에 있던 부모면 이 턴에 **보낸** 부모 값(하위 단계는 [baselineSubtasks]), 새 부모면 null.
         * 저장이 이것을 기준선으로 넘겨야 초안 뒤 할 일 화면에서 고친 값이 이긴다.
         */
        val baseline: TaskUiState? = null,
        /**
         * 보낸 부모의 하위 단계 — 저장이 이 중 카드에서 빠진 것을 지운다. null은 이 키가 없던 옛 카드 또는
         * 새 부모, 빈 목록은 보낸 부모에 하위 단계가 없었음.
         */
        val baselineSubtasks: List<SubtaskUiState>? = null,
        val turnIndex: Int? = null,
    ) : MessageUiState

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

    /** 중앙 시스템 라인(되돌리기 안내 등) — AI 발화가 아니라 👍/신고가 붙지 않는다. */
    @Serializable
    @SerialName("system")
    data class System(val text: String) : MessageUiState

    /** 쪼개기 카드를 저장한 뒤 부모가 놓인 자리 — 문구는 그릴 때 만든다. [plannedFor]가 null이면 할 일 탭이다. */
    @Serializable
    @SerialName("save_notice")
    data class SaveNotice(
        val plannedFor: String?,
        val plannedTime: String? = null,
        val estimatedMinutes: Int? = null,
    ) : MessageUiState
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

/** 저장이 반영할 부모 한 그루 — 카드가 진실 공급원이다(서버 스냅샷을 다시 읽지 않는다). */
internal fun MessageUiState.SplitCard.toTask(): Task =
    parent.toTask().copy(subtasks = subtasks.map { Subtask(id = it.id, title = it.title) })

internal fun MessageUiState.SplitCard.baselineTask(): Task? =
    baseline?.toTask()?.copy(subtasks = baselineSubtasks.orEmpty().map { Subtask(id = it.id, title = it.title) })

/** 저장 행 payload 형식 — 다른 앱 버전이 쓴 행도 읽도록 모르는 키는 버린다(없는 필드는 기본값). */
private val TRANSCRIPT_JSON = Json { ignoreUnknownKeys = true }

/** 사용자 발화·시스템 라인·저장 안내는 고치거나 지울 일이 없어 id가 비어 있다. */
internal fun MessageUiState.toStored(): StoredMessage = StoredMessage(
    messageId = when (this) {
        is MessageUiState.Ai -> id
        is MessageUiState.DumpCard -> id
        is MessageUiState.SplitCard -> id
        is MessageUiState.ProposalCard -> id
        is MessageUiState.User, is MessageUiState.System, is MessageUiState.SaveNotice, MessageUiState.Typing -> ""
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

/**
 * dumped 턴이 띄우는 카드 — **CREATED만**(CHANGED는 조용히 기기에 반영된다). 만든 것이 없으면 카드도
 * 없다. 전부 체크된 채 뜨고 사용자는 빼는 쪽으로 고른다.
 */
internal fun dumpCard(turn: ChatResponse.Tasks, turnSeq: Int, sessionId: String): MessageUiState.DumpCard? {
    val created = turn.tasks.filter { turn.changes[it.id] == ChangeType.CREATED }
    if (created.isEmpty()) return null
    return MessageUiState.DumpCard(
        // 턴 스코프 — 한 턴이 한 장을 낸다.
        id = "dump#$turnSeq",
        items = created.map { it.toUiState() },
        checked = created.map { it.id }.toSet(),
        sessionId = sessionId,
        turnIndex = turnSeq,
    )
}

/** splited 턴의 부모 카드. [sent]는 이 턴에 보낸 스냅샷이다. */
internal fun splitCard(
    turn: ChatResponse.Tasks,
    turnSeq: Int,
    sessionId: String,
    sent: List<Task>,
): MessageUiState.SplitCard? {
    // 스냅샷에는 이미 쪼갠 부모도 하위 단계를 단 채 오므로, 이번 턴에 생기거나 바뀐 하위 단계로 고른다.
    val parent = turn.tasks.firstOrNull { task -> task.subtasks.any { it.id in turn.changes } } ?: return null
    val sentParent = sent.find { it.id == parent.id }
    return MessageUiState.SplitCard(
        // 부모 + 턴 스코프 — 저장된 카드와 같은 부모의 다음 카드가 키를 공유하면 저장·편집 인텐트가
        // 잠긴 카드를 가리킨다.
        id = "split#${parent.id}#$turnSeq",
        // 응답은 기존 부모의 날짜를 돌려주지 않는다 — 보낸 날짜·시각을 채워야 카드의 null이 "날짜 없음" 하나로 읽힌다.
        // 일정을 지운 응답은 채우지 않아 저장이 보낸 날짜를 지운다.
        parent = parent.toUiState().let { card ->
            if (card.plannedFor != null || sentParent == null || parent.scheduleCleared) card
            else card.copy(plannedFor = sentParent.plannedFor, plannedTime = sentParent.plannedTime)
        },
        subtasks = parent.subtasks.map { it.toUiState() },
        sessionId = sessionId,
        turnIndex = turnSeq,
        baseline = sentParent?.toUiState(),
        baselineSubtasks = sentParent?.subtasks?.map { it.toUiState() },
    )
}

internal val MessageUiState.sessionId: String?
    get() = when (this) {
        is MessageUiState.Ai -> sessionId
        is MessageUiState.DumpCard -> sessionId
        is MessageUiState.SplitCard -> sessionId
        is MessageUiState.ProposalCard -> sessionId
        else -> null
    }

internal val MessageUiState.turnIndex: Int?
    get() = when (this) {
        is MessageUiState.Ai -> turnIndex
        is MessageUiState.DumpCard -> turnIndex
        is MessageUiState.SplitCard -> turnIndex
        is MessageUiState.ProposalCard -> turnIndex
        else -> null
    }
