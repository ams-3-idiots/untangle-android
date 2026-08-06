package com.untangle.feature.chat.presentation

import com.untangle.core.common.model.Importance
import kotlinx.serialization.Serializable

internal enum class ChatMode { None, BrainDump, Split, QuickAdd, WhatNow }

/**
 * 온보딩 분해 실패의 안내 단계 — **온보딩 전용**(일반 챗은 `AiFailed` + 스낵바). [Exhausted]가
 * [ChatMessage.HomeCta]를 여는 이유: 강제 시트를 나갈 문이 그 CTA 하나뿐이다.
 */
internal enum class OnboardingAiFailure { Retrying, Exhausted }

/**
 * Transcript 한 줄(= frozen history + live [activeSegment]). Rich marker는 데이터를 싣지 않는다 —
 * 화면이 현재 State를 읽어 확장하고, 히스토리엔 비대화형 subtype만 얼려진다([freeze]).
 */
@Serializable
internal sealed interface ChatMessage {

    @Serializable
    data class Ai(val id: String, val text: String) : ChatMessage

    @Serializable
    data class User(val text: String) : ChatMessage

    @Serializable
    data object Typing : ChatMessage

    @Serializable
    data object Confirmation : ChatMessage

    @Serializable
    data object WhatNowPick : ChatMessage

    /** "✨ {label} 모드 전환" label (Figma 189:13470). */
    @Serializable
    data class ModeSwitch(val label: String) : ChatMessage

    /**
     * The four mode chips. 더 이상 시드되지 않지만 남겨 둔다: 도달 불가가 된 QuickAdd/WhatNow 저장
     * 후 분기가 아직 참조하고, 프로세스 데스로 복원되는 옛 히스토리 JSON에도 들어 있을 수 있다.
     */
    @Serializable
    data object ModeChips : ChatMessage

    @Serializable
    data class EntryChips(val canSplit: Boolean) : ChatMessage

    /** 결과 카드 바로 아래에만 붙는다 — 고정 카피 버블은 AI 답변이 아니라 대상이 아니다. */
    @Serializable
    data class Feedback(val id: String) : ChatMessage

    @Serializable
    data object SplitPick : ChatMessage

    @Serializable
    data object HomeCta : ChatMessage
}

/**
 * [id]는 턴 스코프 키([cardId]) — per-card 상태(draft/체크/편집 시트)가 턴을 넘어 새지 않는다.
 * [dueDate]·[dueTime]·[reminderMinutesBefore]·[sourceExcerpt]는 **서버 메타데이터 carry** — 그리지도
 * 편집하지도 않고 담기까지 원본 그대로 실어 나른다(편집 표면이 없어 draft에는 존재하지 않는다).
 */
internal data class SuggestionCard(
    val id: String,
    val title: String,
    val memo: String?,
    val importance: Importance,
    val estimateMinutes: Int?,
    val order: Int? = null,
    val dueDate: String? = null,
    val dueTime: String? = null,
    val reminderMinutesBefore: Int? = null,
    val sourceExcerpt: String? = null,
)

internal data class CardDraft(
    val title: String,
    val memo: String,
    val importance: com.untangle.core.common.model.Importance,
    val minutes: Int?,
)

internal data class WhatNowRecommendation(
    val taskTitle: String?,
    val reason: String,
    val firstStep: String?,
)

internal fun ChatMode.chipLabel(): String = when (this) {
    ChatMode.None -> ""
    ChatMode.QuickAdd -> "할 일 추가"
    ChatMode.BrainDump -> "할 일 쏟아내기"
    ChatMode.WhatNow -> "지금 한 개 정하기"
    ChatMode.Split -> "쪼개기"
}

internal const val GREETING_ID = "greeting"

internal const val GREETING_TEXT =
    "안녕하세요!\nAI 어시스턴트 탱글이에요"

/** **렌더 시점 치환** — 히스토리 시드는 불변이고 표시만 바꾼다(append-only 보존). */
internal fun greetingText(userName: String?): String =
    if (userName.isNullOrBlank()) {
        GREETING_TEXT
    } else {
        "안녕하세요. ${userName} 님!\nAI 어시스턴트 탱글이에요"
    }

internal const val BD_INTRO = "오늘 해야하는 일들을 모두 말씀해주세요.\n제가 정리해드릴게요"

internal const val BD_INTRO_ID = "bd_intro"
internal const val AD_INTRO = "해야 할 일을 한 문장으로 입력하면 제목과 예상 시간을 자동으로 정리해드릴게요 :)"
internal const val CV_INTRO = "지금 상황을 편하게 말해주세요. 새로 생긴 일이나 막히는 상황도 좋아요."
internal const val SP_WRITE_PROMPT = "쪼개고 싶은 일을 작성해주세요"
internal const val MORE_PROMPT = "더 필요한 일이 있으신가요?"

/**
 * **직렬화 전용** — 같은 값의 버튼 라벨은 리소스지만, 이 상수는 [ChatMessage.User]에 실려 히스토리에
 * 얼려지기 때문에 남아 있다(payload가 문구 대신 키를 싣도록 모델을 바꾸면 정리된다).
 */
internal const val SAVE_LABEL = "저장하기"

/* BD 플로우 카피(Figma "Brain dump" 413:11443 · "Break down" 413:11585) — 일반 챗·온보딩 공용. */

/** BD 결과 버블 — 서버 assistantText는 reveal 트리거로만 쓰고 카피는 스크립트다. */
internal const val BD_RESULT_PROMPT = "오늘 할 일을 정리해봤어요."

internal fun startLabel(n: Int): String = if (n > 0) "${n}가지 저장하기" else SAVE_LABEL

internal fun bdSavedText(n: Int): String = "오늘 할 ${n}가지 일을 저장했어요."

internal const val SPLIT_PICK_PROMPT = "이 중에 더 작게 나눠보고 싶은 일이 있나요?"

internal const val SPLIT_SKIP_LABEL = "아직 없어"


internal const val ONGOING_PROMPT = "무엇을 더 정리해볼까요?"

internal const val ALL_DONE_PROMPT =
    "오늘 할 일을 모두 끝냈어요!\n더 해보고 싶은 게 있으면 말씀해주세요."

/**
 * 진입 직후와 저장/스킵 직후가 **같은 함수**를 써서 안내가 갈라질 수 없다. [ChatEntry.FreshStart]가
 * 빈 이유: BD 인트로는 [activeSegment]의 `bd_intro` 경로가 이미 그린다 — 여기서 더 붙이면 안내가 두
 * 번 나온다([ChatEntry.Standard]는 정책 미개입이라 빈 것).
 */
internal fun entryTurns(entry: ChatEntry): List<ChatMessage> = when (entry) {
    ChatEntry.Standard, ChatEntry.FreshStart -> emptyList()
    ChatEntry.Ongoing -> listOf(
        ChatMessage.Ai(ENTRY_ONGOING_ID, ONGOING_PROMPT),
        ChatMessage.EntryChips(canSplit = true),
    )
    ChatEntry.AllDone -> listOf(
        ChatMessage.Ai(ENTRY_ALL_DONE_ID, ALL_DONE_PROMPT),
        ChatMessage.EntryChips(canSplit = false),
    )
}

internal const val ENTRY_ONGOING_ID = "entry_ongoing"
internal const val ENTRY_ALL_DONE_ID = "entry_all_done"

internal const val ONB_GREETING_ID = "onb_greeting"
internal const val ONB_GREETING_TEXT = GREETING_TEXT

/**
 * 온보딩 첫 질문 — 같은 단계의 일반 챗 카피([SP_WRITE_PROMPT])와 **id를 나눈다**: 한 id에 두 카피가
 * 실리면 얼려진 히스토리가 어느 문장이었는지 잃는다.
 */
internal const val ONB_ASK_ID = "onb_ask"
internal const val ONB_ASK_TEXT = "오늘 꼭 끝내고 싶은 일 한 가지는 무엇인가요?"

// TODO(디자인 카피): 온보딩 실패·완주 버블 문구는 임시본(#131 당시 디자인 정본 부재) — 확정 카피 도착 시 교체.
internal const val ONB_AI_FAILED_ID = "onb_ai_failed"
internal const val ONB_AI_FAILED_TEXT = "불러오기를 실패했어요"

internal const val ONB_DONE_TEXT = "좋아요, 오늘의 준비는 끝났어요! 이제 홈에서 하나씩 시작해볼까요?"

internal val GREETING_IDS: Set<String> = setOf(GREETING_ID, ONB_GREETING_ID)

internal fun ChatMessage.Ai.displayText(userName: String?): String =
    if (id in GREETING_IDS) greetingText(userName) else text

internal const val BD_RESULT_BASE = "bd_result"
internal const val AD_RESULT_BASE = "ad_result"
internal const val SP_TURN_BASE = "sp_turn"
internal const val CV_RESULT_BASE = "cv_result"

/**
 * 결과 AI 버블의 **턴 스코프 id** — 결정적([activeSegment]가 매 렌더 재계산하는 순수 파생이라
 * 난수·시각 불가)·턴 중 불변(👍 유지)·턴 간 상이(고정이면 새 턴이 직전 턴의 👍를 물려받는다).
 */
internal fun resultId(base: String, turnSeq: Int): String = "$base#$turnSeq"

/**
 * 결과 **카드** id. 카드 id는 draft·체크·편집 시트의 키다: 턴마다 재사용되면(`"sp0"`) `copy`로
 * 이어지는 경로에서 직전 턴의 편집값이 새 턴의 같은 인덱스 카드에 붙는다.
 */
internal fun cardId(prefix: String, index: Int, turnSeq: Int): String =
    resultId("$prefix$index", turnSeq)

internal fun greetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(GREETING_ID, GREETING_TEXT),
)

internal fun onboardingGreetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT),
)

/**
 * 현재 세그먼트를 히스토리로 얼린다: 비대화형 턴만 남기고 live marker를 떨군다 — 얼려진 마커가 새
 * State를 읽어 재확장되는 것을 막는 장치. EntryChips/ModeChips는 정적 피커라 남아도 재확장되지 않는다.
 */
internal fun ChatContract.State.freeze(): List<ChatMessage> =
    history + activeSegment(this).filter {
        it is ChatMessage.Ai || it is ChatMessage.User ||
            it is ChatMessage.ModeSwitch || it is ChatMessage.ModeChips ||
            it is ChatMessage.EntryChips
    }

/**
 * **현재 모드 세그먼트**를 만드는 순수 리듀서 — 결정적(같은 state → 같은 리스트)이라 렌더마다 안전히
 * 재계산된다(난수·시각 금지). 인트로는 [ChatContract.State.introShown] 가드를 받는다 — mid-flow면
 * 직전 [freeze]로 인트로가 이미 히스토리에 있어 다시 붙이면 두 번 보인다.
 */
internal fun activeSegment(state: ChatContract.State): List<ChatMessage> = buildList {
    if (state.mode != ChatMode.None && state.chipEntered && !state.fromContext) {
        add(ChatMessage.User(state.mode.chipLabel()))
        add(ChatMessage.ModeSwitch(state.mode.chipLabel()))
    }
    when (state.mode) {
        // 온보딩에서 판정이 축하 분기로 끝나면(정원 폴백) 대화도 입력도 닫혀 강제 시트를 나갈 문이
        // 없다 — 여기서 연다.
        ChatMode.None -> if (state.onboarding && state.entry == ChatEntry.AllDone) {
            add(ChatMessage.HomeCta)
        }

        ChatMode.BrainDump -> {
            if (!state.introShown) add(ChatMessage.Ai(BD_INTRO_ID, BD_INTRO))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) add(ChatMessage.Typing)
            if (state.assistantText != null) {
                val bdResultId = resultId(BD_RESULT_BASE, state.turnSeq)
                if (state.resultCards.isNotEmpty()) {
                    add(ChatMessage.Ai(bdResultId, BD_RESULT_PROMPT))
                    add(ChatMessage.Confirmation)
                    add(ChatMessage.Feedback(bdResultId))
                } else {
                    // 카드 0개 = 실행할 일을 못 뽑은 턴 — 픽 카피면 카드 없는 모순 화면이라 서버의
                    // 재입력 안내를 그대로 노출한다(입력바 재전송이 새 dump를 시작한다).
                    add(ChatMessage.Ai(bdResultId, state.assistantText))
                }
            }
            if (state.committed) {
                add(ChatMessage.User(startLabel(state.savedCount)))
                add(ChatMessage.Ai("bd_saved", bdSavedText(state.savedCount)))
                add(ChatMessage.ModeSwitch(ChatMode.Split.chipLabel()))
                add(ChatMessage.Ai("bd_split_q", SPLIT_PICK_PROMPT))
                add(ChatMessage.SplitPick)
            }
        }

        ChatMode.QuickAdd -> {
            if (!state.introShown) add(ChatMessage.Ai("ad_intro", AD_INTRO))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) add(ChatMessage.Typing)
            state.assistantText?.let { text ->
                val adResultId = resultId(AD_RESULT_BASE, state.turnSeq)
                add(ChatMessage.Ai(adResultId, text))
                if (state.resultCards.isNotEmpty()) {
                    add(ChatMessage.Confirmation)
                    add(ChatMessage.Feedback(adResultId))
                }
            }
            if (state.committed) {
                add(ChatMessage.User(SAVE_LABEL))
                add(ChatMessage.Ai("ad_saved", "'${state.savedTitle.orEmpty()}'를 할 일 목록으로 저장했어요."))
                // 진입점이 은퇴해 도달 불가한 분기 — 모드 코드는 유지하므로 옛 4모드 칩 마무리도 그대로.
                add(ChatMessage.Ai("ad_more", MORE_PROMPT))
                add(ChatMessage.ModeChips)
            }
        }

        ChatMode.Split -> {
            if (state.splitTarget == null && state.pickTargets.isNotEmpty()) {
                // 질문 버블은 칩 진입에만 — 칩을 거치지 않고 이 단계에 서 있으면 무엇을 고르라는
                // 안내가 이미 히스토리에 있어 두 번 묻는 꼴이 된다.
                if (state.chipEntered) add(ChatMessage.Ai("sp_pick_prompt", SPLIT_PICK_PROMPT))
                add(ChatMessage.SplitPick)
            } else if (state.splitTarget == null) {
                // 온보딩은 "쪼갤 일"이 아니라 "오늘 끝낼 한 가지"를 묻는다. 중복 렌더 가드는 불필요:
                // 대상이 생기면 SplitTargetCreated가 이 버블을 얼리고 이 분기 자체가 꺼진다.
                if (state.onboarding) add(ChatMessage.Ai(ONB_ASK_ID, ONB_ASK_TEXT))
                else add(ChatMessage.Ai("sp_write_prompt", SP_WRITE_PROMPT))
            } else {
                if (state.onboardingFailure != null) {
                    add(ChatMessage.Ai(ONB_AI_FAILED_ID, ONB_AI_FAILED_TEXT))
                }
                if (state.thinking) {
                    add(ChatMessage.Typing)
                } else {
                    val spTurnId = resultId(SP_TURN_BASE, state.turnSeq)
                    state.assistantText?.let { add(ChatMessage.Ai(spTurnId, it)) }
                    if (state.resultVisible && state.resultCards.isNotEmpty()) {
                        add(ChatMessage.Confirmation)
                        add(ChatMessage.Feedback(spTurnId))
                    }
                }
                if (state.onboardingFailure == OnboardingAiFailure.Exhausted) {
                    add(ChatMessage.HomeCta)
                }
                if (state.committed) {
                    add(ChatMessage.User(SAVE_LABEL))
                    add(ChatMessage.Ai("sp_saved", "'${state.splitTarget}' 할 일에 ${state.savedCount}가지의 하위 항목을 추가했어요."))
                    if (state.onboarding) {
                        add(ChatMessage.Ai("onb_done", ONB_DONE_TEXT))
                        add(ChatMessage.HomeCta)
                    }
                }
            }
        }

        ChatMode.WhatNow -> {
            if (!state.introShown) add(ChatMessage.Ai("cv_intro", CV_INTRO))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) add(ChatMessage.Typing)
            if (state.whatNowRec != null) {
                val cvResultId = resultId(CV_RESULT_BASE, state.turnSeq)
                state.assistantText?.let { add(ChatMessage.Ai(cvResultId, it)) }
                add(ChatMessage.WhatNowPick)
                add(ChatMessage.Feedback(cvResultId))
            }
            if (state.committed) {
                add(ChatMessage.User(SAVE_LABEL))
                add(ChatMessage.Ai("cv_saved", "'${state.savedTitle.orEmpty()}'를 할 일 목록으로 저장했어요."))
                add(ChatMessage.Ai("cv_more", MORE_PROMPT))
                add(ChatMessage.ModeChips)
            }
        }
    }
}

internal fun serializeTranscript(messages: List<ChatMessage>, targetId: String?): String =
    messages.mapNotNull { message ->
        when (message) {
            is ChatMessage.Ai ->
                (if (message.id == targetId) "[신고 대상] " else "") + "AI: ${message.text}"
            is ChatMessage.User -> "사용자: ${message.text}"
            ChatMessage.Typing,
            ChatMessage.Confirmation,
            ChatMessage.WhatNowPick,
            ChatMessage.ModeChips,
            ChatMessage.SplitPick,
            ChatMessage.HomeCta,
            -> null
            is ChatMessage.EntryChips -> null
            is ChatMessage.ModeSwitch -> null
            is ChatMessage.Feedback -> null
        }
    }.joinToString("\n")
