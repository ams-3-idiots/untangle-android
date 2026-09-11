package com.untangle.feature.chat.presentation

import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatRecordMessage
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import kotlinx.serialization.Serializable

/**
 * One item in the chat transcript(= [ChatContract.State.history] + live [activeSegment]).
 * `@Serializable`로 scrollback이 프로세스 데스를 살아남는다; 히스토리에 얼려지는 것은 비대화형
 * subtype뿐이라 payload는 strings/enums다.
 */
@Serializable
internal sealed interface ChatMessage {

    /**
     * AI bubble. [id]는 **결정적**(e.g. `"greeting"`) — 렌더마다 재계산되는 파생 리스트여도 👍/신고
     * 대상이 안정된 키를 갖는다. 대화 턴 결과 버블은 거기에 더해 턴 스코프([resultId]).
     */
    @Serializable
    data class Ai(val id: String, val text: String) : ChatMessage

    @Serializable
    data class User(val text: String) : ChatMessage

    @Serializable
    data object Typing : ChatMessage

    /** 온보딩을 나가는 [홈으로 가기] CTA marker. */
    @Serializable
    data object HomeCta : ChatMessage

    /**
     * dumped 턴이 **새로 만든** 항목 카드 — 여기 있는 동안은 기기에 없다(체크한 것만 [saved]로 넘어간다).
     * 저장 뒤에도 히스토리에 남아 무엇을 담았는지 되짚을 수 있다.
     */
    @Serializable
    data class DumpCard(
        val id: String,
        val items: List<CardTask>,
        val checked: Set<String>,
        val saved: Boolean = false,
    ) : ChatMessage

    /**
     * splited 턴의 부모 카드 — 여기 있는 동안은 기기에 없다(「할 일 수정」 시트가 [parent]·[subtasks]를
     * 고치고 [저장하기]가 반영한다). 저장 전 카드는 다음 쪼개기 답이 갈아 끼우고([withSplitCard]),
     * [saved]로 잠긴 카드는 남아 무엇을 저장했는지 되짚을 수 있다.
     */
    @Serializable
    data class SplitCard(
        val id: String,
        val parent: CardTask,
        val subtasks: List<CardSubtask>,
        val saved: Boolean = false,
        /** 앞선 초안을 갈아 끼운 카드 — [더 쪼개기]가 저장 전 카드에만 뜨므로 이것이 그 흔적이다. */
        val regenerated: Boolean = false,
    ) : ChatMessage

    /** 중앙 시스템 라인(되돌리기 안내 등) — AI 발화가 아니라 👍/신고가 붙지 않는다. */
    @Serializable
    data class System(val text: String) : ChatMessage
}

/**
 * 카드에 실리는 할 일 — 도메인 `Task`의 직렬화 사본이다(도메인 모델에 직렬화 어노테이션을
 * 붙이지 않는다). 카드가 히스토리에 얼려지므로 payload는 직렬화 가능해야 한다.
 */
@Serializable
internal data class CardTask(
    val id: String,
    val title: String,
    val description: String = "",
    val estimatedMinutes: Int? = null,
    val remindAt: String? = null,
)

/** [isDone] = 「할 일 수정」 시트에서 완료로 체크된 단계 — 저장 시 `done` 상태로 반영된다. */
@Serializable
internal data class CardSubtask(val id: String, val title: String, val isDone: Boolean = false)

internal fun Task.toCardTask(): CardTask = CardTask(
    id = id,
    title = title,
    description = description,
    estimatedMinutes = estimatedMinutes,
    remindAt = remindAt,
)

internal fun CardTask.toTask(): Task = Task(
    id = id,
    title = title,
    description = description,
    remindAt = remindAt,
    estimatedMinutes = estimatedMinutes,
)

/** 저장이 반영할 부모 한 그루 — 카드가 진실 공급원이다(서버 스냅샷을 다시 읽지 않는다). */
internal fun ChatMessage.SplitCard.toTask(): Task =
    parent.toTask().copy(subtasks = subtasks.map { Subtask(id = it.id, title = it.title) })

internal const val GREETING_ID = "greeting"

/** 일반 세션 인사 — 개인화하지 않는다(개행은 카피의 일부). */
internal const val GREETING_TEXT =
    "안녕하세요!\n오늘 무엇을 함께 계획해볼까요?"

/**
 * 온보딩 인사 렌더 카피 — **렌더 시점 치환**: 히스토리 시드는 불변, 표시만 바꾼다(이름이 비동기로 늦게
 * 도착해도 반영·히스토리 재작성 없음 = append-only 보존). 개행(`\n`)은 카피의 일부다.
 */
internal fun greetingText(userName: String?): String =
    if (userName.isNullOrBlank()) {
        ONB_GREETING_TEXT
    } else {
        "안녕하세요, ${userName}님!\n만나서 반가워요!"
    }

/** 온보딩 인사 버블 — 일반 세션 인사와 카피가 다르다(이쪽만 이름으로 개인화된다). */
internal const val ONB_GREETING_ID = "onb_greeting"
internal const val ONB_GREETING_TEXT = "안녕하세요!\n만나서 반가워요!"

/**
 * 온보딩 첫 질문 — 일반 챗의 진입 안내와 **id를 나눈다**: 한 id에 두 카피가 실리면 얼려진 히스토리가
 * 어느 문장이었는지 잃는다.
 */
internal const val ONB_ASK_ID = "onb_ask"
internal const val ONB_ASK_TEXT = "오늘 꼭 끝내고 싶은 일 한 가지는 무엇인가요?"

// TODO(디자인 카피): 온보딩 완주 버블 문구는 임시본 — 확정 카피 도착 시 교체.
internal const val ONB_DONE_ID = "onb_done"
internal const val ONB_DONE_TEXT = "좋아요, 오늘의 준비는 끝났어요! 이제 홈에서 하나씩 시작해볼까요?"

/** 렌더 시점에 [greetingText]로 카피가 치환되는 인사 버블 id — 온보딩뿐(일반 세션 인사는 개인화 없음). */
internal val GREETING_IDS: Set<String> = setOf(ONB_GREETING_ID)

/** [ChatMessage.Ai] 버블의 표시 카피 — 인사([GREETING_IDS])면 개인화, 그 외 원문. */
internal fun ChatMessage.Ai.displayText(userName: String?): String =
    if (id in GREETING_IDS) greetingText(userName) else text

/**
 * 그릴 수 없는 턴의 말풍선 카피. 리소스가 아닌 이유: [ChatMessage.Ai]의 `text`가 되어 히스토리에
 * **직렬화**된다 — 옮기려면 payload가 문구 대신 키를 싣도록 모델을 바꿔야 한다.
 */
internal const val UNKNOWN_TURN_TEXT = "이 답변을 표시하려면 앱을 업데이트해 주세요."

internal const val TURN_RESULT_BASE = "turn"

/**
 * 결과 AI 버블의 **턴 스코프 id** = `"<base>#<turnSeq>"` — 결정적·턴 중 불변(👍 유지)·턴 간 상이
 * (고정이면 새 턴이 직전 턴의 👍를 물려받는다).
 */
internal fun resultId(base: String, turnSeq: Int): String = "$base#$turnSeq"

/* 09/09 개정 카피 — 전부 [ChatMessage]에 실려 히스토리에 **직렬화**되므로 리소스가 아니라 상수다. */

/** [쏟아내기] 칩 안내 3종 — 탭할 때 하나를 뽑는다(어느 것이 뽑혔는지는 얼려진 히스토리가 안다). */
internal val DUMP_INTROS: List<String> = listOf(
    "지금 생각나는 일들을 전부 말씀해주세요!\n제가 정리해드릴게요",
    "오늘 해야하는 일들을 아무렇게나 말씀해주세요.\n제가 정리해드릴게요",
    "아무렇게나 적으시면 정리해서 할 일에 추가해드릴게요.",
)

internal const val DUMP_INTRO_ID = "dump_intro"
internal const val SPLIT_INTRO_ID = "split_intro"
internal const val SPLIT_INTRO_TEXT = "시작하기 어려운 일은 무엇인가요?"

internal const val RESTART_NOTICE = "새로운 대화를 시작했어요 · 이전 대화는 저장되지 않아요"

/* 사용자 말풍선으로 남고 그대로 서버로 가는 문구 — 화면이 아니라 여기서 만든다(전송값 = 표시값). */

internal fun dumpSavedText(titles: List<String>): String = "${titles.joinToString(", ")} 저장했어"

internal fun splitRequestText(title: String): String = "$title 쪼개줘"

internal fun regenerateSplitText(title: String): String = "$title 더 쪼개줘"

/** Leading turn: 인사 한 줄뿐 — 진입 칩은 State를 읽어 대화 꼬리에 그린다. */
internal fun greetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(GREETING_ID, GREETING_TEXT),
)

/** 온보딩 시드: 인사 + 첫 질문. 온보딩엔 진입 칩이 없다. */
internal fun onboardingGreetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT),
    ChatMessage.Ai(ONB_ASK_ID, ONB_ASK_TEXT),
)

/**
 * 히스토리 뒤에 붙는 **live 마커** — 얼려지지 않는 둘뿐이다. 순수 함수(같은 state → 같은 리스트)라
 * 렌더마다 재계산해도 안전하고, 새 턴을 세우는 reduce 분기가 마커를 따로 지울 필요가 없다.
 */
internal fun activeSegment(state: ChatContract.State): List<ChatMessage> = buildList {
    if (state.thinking) add(ChatMessage.Typing)
    if (state.homeCtaVisible) add(ChatMessage.HomeCta)
}

/** Report 본문 직렬화 — 텍스트 턴만, 신고 대상 라인은 `"[신고 대상] "` 프리픽스, 마커류 생략. 순수 함수. */
internal fun serializeTranscript(messages: List<ChatMessage>, targetId: String?): String =
    messages.mapNotNull { message ->
        when (message) {
            is ChatMessage.Ai ->
                (if (message.id == targetId) "[신고 대상] " else "") + "AI: ${message.text}"
            is ChatMessage.User -> "사용자: ${message.text}"
            ChatMessage.Typing, ChatMessage.HomeCta -> null
            // 카드도 AI가 낸 답이다 — 빠뜨리면 신고 본문이 사용자가 본 것과 달라진다.
            is ChatMessage.DumpCard -> message.items.joinToString("\n") { "AI: - ${it.title}" }
            is ChatMessage.SplitCard ->
                (listOf("AI: ${message.parent.title}") + message.subtasks.map { "- ${it.title}" })
                    .joinToString("\n")
            is ChatMessage.System -> "안내: ${message.text}"
        }
    }.joinToString("\n")

/**
 * 기기에 남기는 것은 사용자 발화 · 대화 턴 응답 · 진입 칩이 띄운 안내([RECORDED_INTRO_IDS])다.
 * 안내를 남기는 이유: 그 뒤의 사용자 발화가 무엇에 답한 것인지가 재진입 화면에서 사라진다.
 * 인사·마커는 그대로 제외한다 — 얼려 두면 카피를 고칠 때마다 기록이 옛 문장으로 갈린다.
 */
internal fun List<ChatMessage>.toRecordMessages(): List<ChatRecordMessage> = mapNotNull { message ->
    when {
        message is ChatMessage.User ->
            ChatRecordMessage(id = "", fromUser = true, text = message.text)

        message is ChatMessage.Ai &&
            (message.id.startsWith("$TURN_RESULT_BASE#") || message.id in RECORDED_INTRO_IDS) ->
            ChatRecordMessage(id = message.id, fromUser = false, text = message.text)

        else -> null
    }
}

/** 진입 칩이 띄우는 안내 버블 id — 턴 스코프가 아니라 고정 id다(카피는 버블이 싣고 온다). */
private val RECORDED_INTRO_IDS: Set<String> = setOf(DUMP_INTRO_ID, SPLIT_INTRO_ID)

internal fun List<ChatRecordMessage>.toChatMessages(): List<ChatMessage> = map { record ->
    if (record.fromUser) ChatMessage.User(record.text) else ChatMessage.Ai(record.id, record.text)
}

/**
 * dumped 턴이 띄우는 카드 — **CREATED만**(EDITED는 조용히 기기에 반영된다). 만든 것이 없으면 카드도
 * 없다. 전부 체크된 채 뜨고 사용자는 빼는 쪽으로 고른다.
 */
internal fun dumpCard(turn: ChatTurn.Tasks, turnSeq: Int): ChatMessage.DumpCard? {
    val created = turn.tasks.filter { turn.changes[it.id] == ChangeType.CREATED }
    if (created.isEmpty()) return null
    return ChatMessage.DumpCard(
        // 턴 스코프 — 한 턴이 한 장을 낸다.
        id = "dump#$turnSeq",
        items = created.map { it.toCardTask() },
        checked = created.map { it.id }.toSet(),
    )
}

/**
 * splited 턴의 부모 카드를 얹는다. 새 부모 초안은 서버가 모르는 항목이라 다시 쪼개면 부모 id가 바뀐다 —
 * 그래서 [더 쪼개기]로 누른 카드를 먼저 갈아 끼우고, 부모 id 일치는 버튼 없이 다시 쪼갠 경우만 잡는다.
 */
internal fun List<ChatMessage>.withSplitCard(
    turn: ChatTurn.Tasks,
    turnSeq: Int,
    regenerateCardId: String?,
): List<ChatMessage> {
    val parent = turn.tasks.firstOrNull { it.subtasks.isNotEmpty() } ?: return this
    val drafts = filterIsInstance<ChatMessage.SplitCard>().filterNot { it.saved }
    val replaced = drafts.find { it.id == regenerateCardId }
        ?: drafts.find { it.parent.id == parent.id }
    val card = ChatMessage.SplitCard(
        // 부모 + 턴 스코프 — 저장된 카드와 같은 부모의 다음 카드가 키를 공유하면 저장·편집 인텐트가
        // 잠긴 카드를 가리킨다.
        id = "split#${parent.id}#$turnSeq",
        parent = parent.toCardTask(),
        subtasks = parent.subtasks.map { CardSubtask(id = it.id, title = it.title) },
        regenerated = replaced != null,
    )
    return if (replaced == null) this + card else map { if (it == replaced) card else it }
}

/** 인사 버블을 걷어낸다 — 칩을 고른 순간 인사는 자리를 안내 문구에 내준다. */
internal fun List<ChatMessage>.dropGreeting(): List<ChatMessage> =
    filterNot { it is ChatMessage.Ai && it.id == GREETING_ID }
