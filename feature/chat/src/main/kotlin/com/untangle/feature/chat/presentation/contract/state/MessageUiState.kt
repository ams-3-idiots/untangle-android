package com.untangle.feature.chat.presentation.contract.state

import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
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
     * AI bubble. [id]는 **결정적**(e.g. `"greeting"`) — 저장 행을 고치는 키이자 전사 판정(진입 칩·온보딩 완주)의
     * 키다. 턴 결과 버블은 턴 스코프([resultId])이고 그 id가 카드 👍/신고 대상이다.
     */
    @Serializable
    @SerialName("ai")
    data class Ai(val id: String, val text: String) : MessageUiState

    @Serializable
    @SerialName("user")
    data class User(val text: String) : MessageUiState

    @Serializable
    @SerialName("typing")
    data object Typing : MessageUiState

    /** 온보딩을 나가는 [홈으로 가기] CTA marker. */
    @Serializable
    @SerialName("home_cta")
    data object HomeCta : MessageUiState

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
    ) : MessageUiState

    /**
     * splited 턴의 부모 카드 — 여기 있는 동안은 기기에 없다(「할 일 수정」 시트가 [parent]·[subtasks]를
     * 고치고 [저장하기]가 반영한다). 저장 전 카드는 다음 쪼개기 답이 갈아 끼우고([splitCard]),
     * [saved]로 잠긴 카드는 남아 무엇을 저장했는지 되짚을 수 있다.
     */
    @Serializable
    @SerialName("split_card")
    data class SplitCard(
        val id: String,
        val parent: TaskUiState,
        val subtasks: List<SubtaskUiState>,
        val saved: Boolean = false,
        /** 앞선 초안을 갈아 끼운 카드 — [더 쪼개기]가 저장 전 카드에만 뜨므로 이것이 그 흔적이다. */
        val regenerated: Boolean = false,
        val sessionId: String? = null,
        /**
         * 이미 할 일 목록에 있던 부모면 이 턴에 **보낸** 부모 값(하위 단계 없이), 새 부모면 null. 저장이 이것을
         * 기준선(`sent`)으로 넘겨야 초안 뒤 할 일 화면에서 고친 값이 이긴다.
         */
        val baseline: TaskUiState? = null,
    ) : MessageUiState

    /** 중앙 시스템 라인(되돌리기 안내 등) — AI 발화가 아니라 👍/신고가 붙지 않는다. */
    @Serializable
    @SerialName("system")
    data class System(val text: String) : MessageUiState
}

/** 저장이 반영할 부모 한 그루 — 카드가 진실 공급원이다(서버 스냅샷을 다시 읽지 않는다). */
internal fun MessageUiState.SplitCard.toTask(): Task =
    parent.toTask().copy(subtasks = subtasks.map { Subtask(id = it.id, title = it.title) })

/** 저장 행 payload 형식 — 다른 앱 버전이 쓴 행도 읽도록 모르는 키는 버린다(없는 필드는 기본값). */
private val TRANSCRIPT_JSON = Json { ignoreUnknownKeys = true }

/** 사용자 발화·시스템 라인은 고치거나 지울 일이 없어 id가 비어 있다. */
internal fun MessageUiState.toStored(): StoredMessage = StoredMessage(
    messageId = when (this) {
        is MessageUiState.Ai -> id
        is MessageUiState.DumpCard -> id
        is MessageUiState.SplitCard -> id
        is MessageUiState.User, is MessageUiState.System, MessageUiState.Typing, MessageUiState.HomeCta -> ""
    },
    payload = TRANSCRIPT_JSON.encodeToString(MessageUiState.serializer(), this),
)

/** 읽을 수 없는 행(모르는 종류·깨진 payload)은 null — 앱을 죽이지 않고 그 행만 건너뛴다. */
internal fun StoredRow.toUiState(): MessageUiState? =
    runCatching { TRANSCRIPT_JSON.decodeFromString(MessageUiState.serializer(), payload) }.getOrNull()

internal const val TURN_RESULT_BASE = "turn"

/**
 * 결과 AI 버블의 **턴 스코프 id** = `"<base>#<turnSeq>"` — 결정적·턴 중 불변(👍 유지)·턴 간 상이
 * (고정이면 새 턴이 직전 턴의 👍를 물려받는다).
 */
internal fun resultId(base: String, turnSeq: Int): String = "$base#$turnSeq"

/** Report 본문 직렬화 — 텍스트 턴만, 신고 대상 라인은 `"[신고 대상] "` 프리픽스, 마커류 생략. 순수 함수. */
internal fun serializeTranscript(messages: List<MessageUiState>, targetId: String?): String =
    messages.mapNotNull { message ->
        when (message) {
            is MessageUiState.Ai ->
                (if (message.id == targetId) "[신고 대상] " else "") + "AI: ${message.text}"
            is MessageUiState.User -> "사용자: ${message.text}"
            MessageUiState.Typing, MessageUiState.HomeCta -> null
            // 카드도 AI가 낸 답이다 — 빠뜨리면 신고 본문이 사용자가 본 것과 달라진다.
            is MessageUiState.DumpCard -> message.items.joinToString("\n") { "AI: - ${it.title}" }
            is MessageUiState.SplitCard ->
                (listOf("AI: ${message.parent.title}") + message.subtasks.map { "- ${it.title}" })
                    .joinToString("\n")
            is MessageUiState.System -> "안내: ${message.text}"
        }
    }.joinToString("\n")

/**
 * dumped 턴이 띄우는 카드 — **CREATED만**(EDITED는 조용히 기기에 반영된다). 만든 것이 없으면 카드도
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
    )
}

/**
 * splited 턴의 부모 카드와, 그 카드가 **같은 자리에서** 갈아 끼울 저장 전 카드 id(null이면 뒤에 붙인다).
 * 새 부모 초안은 서버가 모르는 항목이라 다시 쪼개면 부모 id가 바뀐다 — 그래서 [더 쪼개기]로 누른 카드를
 * 먼저 찾고, 부모 id 일치는 버튼 없이 다시 쪼갠 경우만 잡는다. [sent]는 이 턴에 보낸 스냅샷이다.
 */
internal fun List<MessageUiState>.splitCard(
    turn: ChatTurn.Tasks,
    turnSeq: Int,
    regenerateCardId: String?,
    sessionId: String,
    sent: List<Task>,
): Pair<String?, MessageUiState.SplitCard>? {
    val parent = turn.tasks.firstOrNull { it.subtasks.isNotEmpty() } ?: return null
    val drafts = filterIsInstance<MessageUiState.SplitCard>().filterNot { it.saved }
    val replaced = drafts.find { it.id == regenerateCardId }
        ?: drafts.find { it.parent.id == parent.id }
    val card = MessageUiState.SplitCard(
        // 부모 + 턴 스코프 — 저장된 카드와 같은 부모의 다음 카드가 키를 공유하면 저장·편집 인텐트가
        // 잠긴 카드를 가리킨다.
        id = "split#${parent.id}#$turnSeq",
        parent = parent.toUiState(),
        subtasks = parent.subtasks.map { it.toUiState() },
        regenerated = replaced != null,
        sessionId = sessionId,
        baseline = sent.find { it.id == parent.id }?.toUiState(),
    )
    return replaced?.id to card
}
