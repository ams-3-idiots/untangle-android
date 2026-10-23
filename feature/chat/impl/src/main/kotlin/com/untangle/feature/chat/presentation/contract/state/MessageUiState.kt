package com.untangle.feature.chat.presentation.contract.state

import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TangleAnswer
import com.untangle.feature.chat.domain.model.TangleBriefing
import com.untangle.feature.chat.domain.model.TangleProposal
import com.untangle.feature.chat.domain.model.TangleQuestion
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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
    ) : MessageUiState

    @Serializable
    @SerialName("user")
    data class User(val text: String) : MessageUiState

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

    /** 중앙 시스템 라인(되돌리기 안내 등) — AI 발화가 아니라 👍/신고가 붙지 않는다. */
    @Serializable
    @SerialName("system")
    data class System(val text: String) : MessageUiState

    /**
     * 새 탱글의 제안 카드 하나 — 상위 항목 하나의 변경. 수락하면 [TangleProposal.content]의 연산을 기기에 적용하고,
     * 수락·거절 결과는 채팅이 아니라 동기화로만 보낸다(새 턴·탱글 답변 없음).
     */
    @Serializable
    @SerialName("tangle_proposal")
    data class ProposalCard(
        val id: String,
        val proposal: TangleProposal,
        val status: ProposalStatus = ProposalStatus.PENDING,
        val sessionId: String? = null,
        val turnIndex: Int? = null,
        /** 적용한 뒤 상위 항목이 놓인 날짜 — null이면 할 일 탭(삭제면 쓰지 않는다). */
        val placedFor: String? = null,
    ) : MessageUiState

    /**
     * 질문 묶음(1~3개). 넘겨보며 답을 고르고 모두 답하면 한 번에 보낸다. [submitted]나 [closed](답하기 전에 새 메시지를
     * 보냄)면 읽기만 한다.
     */
    @Serializable
    @SerialName("tangle_questions")
    data class QuestionCard(
        val id: String,
        val questions: List<TangleQuestion>,
        val answers: Map<String, TangleAnswer> = emptyMap(),
        val index: Int = 0,
        val submitted: Boolean = false,
        val closed: Boolean = false,
        val sessionId: String? = null,
        val turnIndex: Int? = null,
    ) : MessageUiState {
        val complete: Boolean get() = questions.all { it.questionId in answers }
        val answerable: Boolean get() = !submitted && !closed
    }

    /** 오늘 브리핑 — 제안이 아닌 정보 카드라 수락·거절이 없다. */
    @Serializable
    @SerialName("tangle_briefing")
    data class BriefingCard(
        val id: String,
        val briefing: TangleBriefing,
    ) : MessageUiState

    /** 쪼개기 카드를 저장한 뒤 부모가 놓인 자리 — 문구는 그릴 때 만든다. [plannedFor]가 null이면 할 일 탭이다. */
    @Serializable
    @SerialName("save_notice")
    data class SaveNotice(
        val plannedFor: String?,
        val plannedTime: String? = null,
        val estimatedMinutes: Int? = null,
    ) : MessageUiState
}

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
        is MessageUiState.QuestionCard -> id
        is MessageUiState.BriefingCard -> id
        is MessageUiState.User, is MessageUiState.System, is MessageUiState.SaveNotice, MessageUiState.Typing -> ""
    },
    payload = TRANSCRIPT_JSON.encodeToString(MessageUiState.serializer(), this),
)

/** 읽을 수 없는 행(모르는 종류·깨진 payload)은 null — 앱을 죽이지 않고 그 행만 건너뛴다. */
internal fun StoredRow.toUiState(): MessageUiState? =
    runCatching { TRANSCRIPT_JSON.decodeFromString(MessageUiState.serializer(), message.payload) }.getOrNull()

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
internal fun dumpCard(turn: ChatTurn.Tasks, turnSeq: Int, sessionId: String): MessageUiState.DumpCard? {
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
    turn: ChatTurn.Tasks,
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
        is MessageUiState.QuestionCard -> sessionId
        else -> null
    }

internal val MessageUiState.turnIndex: Int?
    get() = when (this) {
        is MessageUiState.Ai -> turnIndex
        is MessageUiState.DumpCard -> turnIndex
        is MessageUiState.SplitCard -> turnIndex
        is MessageUiState.ProposalCard -> turnIndex
        is MessageUiState.QuestionCard -> turnIndex
        else -> null
    }

/** 저장 계약이라 이름을 바꾸지 않는다. APPLYING은 저장하지 않는 순간 상태지만, 쓰기 도중 프로세스가 끝나면 남을 수 있어 수락 가능으로 다룬다. */
@Serializable
internal enum class ProposalStatus { PENDING, APPLYING, ACCEPTED, REJECTED, FAILED }
