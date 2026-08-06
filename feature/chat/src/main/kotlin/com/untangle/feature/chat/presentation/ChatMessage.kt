package com.untangle.feature.chat.presentation

import com.untangle.core.common.model.Importance
import kotlinx.serialization.Serializable

internal enum class ChatMode { None, BrainDump, Split, QuickAdd, WhatNow }

/**
 * 온보딩 전용 분해 실패 단계 — [Exhausted]는 [ChatMessage.HomeCta]를 연다: dismiss 불가 시트를
 * 나갈 문이 그 CTA 하나뿐이다.
 */
internal enum class OnboardingAiFailure { Retrying, Exhausted }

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
     * 더 이상 시드되지 않지만 남겨 둔다: 도달 불가가 된 QuickAdd/WhatNow 저장 후 분기가 아직
     * 참조하고, 프로세스 데스로 복원되는 옛 히스토리 JSON에도 들어 있을 수 있다.
     */
    @Serializable
    data object ModeChips : ChatMessage

    @Serializable
    data class EntryChips(val canSplit: Boolean) : ChatMessage

    /** 결과 카드 바로 아래에만 붙는다 — 인트로·프롬프트·저장 확인은 스크립트 카피지 AI 답변이 아니다. */
    @Serializable
    data class Feedback(val id: String) : ChatMessage

    @Serializable
    data object SplitPick : ChatMessage

    @Serializable
    data object HomeCta : ChatMessage
}

/**
 * [dueDate]·[dueTime]·[reminderMinutesBefore]·[sourceExcerpt]는 그리지도 편집하지도 않고 담기까지
 * 실어 나르는 **서버 메타데이터 carry** — 카드 원본 말고는 그 값이 남을 곳이 없다.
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

/** 개인화는 **렌더 시점 치환** — 히스토리 시드를 고쳐 쓰지 않는다(append-only 보존). */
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
internal const val SAVE_LABEL = "저장하기"

/* BD 플로우 카피(Figma "Brain dump" 413:11443 · "Break down" 413:11585) — 일반 챗·온보딩 공용. */

internal fun bdPickPrompt(limit: Int): String =
    if (limit <= 0) {
        "오늘 할 일을 정리해봤어요."
    } else {
        "오늘 할 일을 정리해봤어요.\n오늘 반드시 끝낼 ${limit}가지를 골라볼까요?"
    }

internal fun startLabel(n: Int): String = if (n > 0) "${n}가지 저장하기" else SAVE_LABEL

internal fun pickLimitNotice(limit: Int): String =
    if (limit <= 0) {
        "오늘 할 일 ${BD_PICK_LIMIT}개가 이미 정해져 있어요"
    } else {
        "오늘 끝낼 일은 ${limit}개까지만 고를 수 있어요"
    }

internal fun bdSavedText(n: Int): String = "오늘 할 ${n}가지 일을 저장했어요."

internal const val SPLIT_PICK_PROMPT = "이 중에 더 작게 나눠보고 싶은 일이 있나요?"

internal const val SPLIT_PICK_CTA = "세분화하기"

internal const val SPLIT_SKIP_LABEL = "아직 없어"

internal fun refillPrompt(remaining: Int, allDone: Boolean): String {
    val ask = "오늘 끝낼 일 ${remaining}개를 더 골라볼까요?"
    return if (allDone) "지금까지 정한 일은 모두 끝냈어요.\n$ask" else ask
}

internal const val SPLIT_ONLY_PROMPT =
    "오늘 할 일은 이미 다 정해졌어요.\n이 중에 더 작게 나눠보고 싶은 일이 있나요?"

internal const val ALL_DONE_PROMPT =
    "오늘 할 일을 모두 끝냈어요!\n푹 쉬다가 내일 다시 만나요."

/**
 * [ChatEntry.FreshStart]가 빈 이유: BD 인트로는 [activeSegment]의 `bd_intro` 경로가 이미 그린다 —
 * 여기서 더 붙이면 안내가 두 번 나온다([ChatEntry.Standard]는 정책 미개입이라 빈 것).
 */
internal fun entryTurns(entry: ChatEntry): List<ChatMessage> = when (entry) {
    ChatEntry.Standard, ChatEntry.FreshStart -> emptyList()
    is ChatEntry.Refill -> listOf(
        ChatMessage.Ai(ENTRY_REFILL_ID, refillPrompt(entry.remaining, allDone = !entry.canSplit)),
        ChatMessage.EntryChips(canSplit = entry.canSplit),
    )
    ChatEntry.SplitOnly -> listOf(ChatMessage.Ai(ENTRY_SPLIT_ID, SPLIT_ONLY_PROMPT))
    ChatEntry.AllDone -> listOf(ChatMessage.Ai(ENTRY_ALL_DONE_ID, ALL_DONE_PROMPT))
}

internal const val ENTRY_REFILL_ID = "entry_refill"
internal const val ENTRY_SPLIT_ID = "entry_split"
internal const val ENTRY_ALL_DONE_ID = "entry_all_done"
internal const val CAP_REJECT_ID = "cap_reject"

internal const val SPLIT_TARGET_REJECTED_NOTICE = "오늘은 자리가 없어 저장하지 않았어요."

internal const val ONB_GREETING_ID = "onb_greeting"
internal const val ONB_GREETING_TEXT = GREETING_TEXT

internal const val ONB_ASK_ID = "onb_ask"
internal const val ONB_ASK_TEXT = "오늘 꼭 끝내고 싶은 일 한 가지는 무엇인가요?"

// TODO(디자인 카피): 온보딩 실패·완주 버블 문구는 임시본(#131 당시 디자인 정본 부재) — 확정 카피 도착 시 교체.
internal const val ONB_AI_FAILED_ID = "onb_ai_failed"
internal const val ONB_AI_FAILED_TEXT = "불러오기를 실패했어요"

internal const val ONB_DONE_TEXT = "좋아요, 오늘의 준비는 끝났어요! 이제 홈에서 하나씩 시작해볼까요?"

internal const val HOME_CTA_LABEL = "홈으로 가기"

internal val GREETING_IDS: Set<String> = setOf(GREETING_ID, ONB_GREETING_ID)

internal fun ChatMessage.Ai.displayText(userName: String?): String =
    if (id in GREETING_IDS) greetingText(userName) else text

internal const val BD_RESULT_BASE = "bd_result"
internal const val AD_RESULT_BASE = "ad_result"
internal const val SP_TURN_BASE = "sp_turn"
internal const val CV_RESULT_BASE = "cv_result"

/**
 * 결과 AI 버블 id에 턴 번호를 박는다 — [activeSegment]가 렌더마다 재계산되는 순수 파생이라
 * 난수·시각을 쓸 수 없고, id를 턴에 걸어 두지 않으면 새 턴이 직전 턴의 👍/신고 상태를 물려받는다.
 */
internal fun resultId(base: String, turnSeq: Int): String = "$base#$turnSeq"

/** 카드 id는 draft·체크·편집 시트의 키 — 턴마다 재사용하면 직전 턴 편집값이 새 카드에 붙는다. */
internal fun cardId(prefix: String, index: Int, turnSeq: Int): String =
    resultId("$prefix$index", turnSeq)

internal fun greetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(GREETING_ID, GREETING_TEXT),
)

internal fun onboardingGreetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT),
)

/**
 * 비대화형 턴만 히스토리에 남기고 live marker는 떨군다 — 얼려진 마커가 새 State를 읽어 재확장되는
 * 것을 막는 장치. EntryChips/ModeChips는 정적 피커라 남아도 재확장되지 않는다.
 */
internal fun ChatContract.State.freeze(): List<ChatMessage> =
    history + activeSegment(this).filter {
        it is ChatMessage.Ai || it is ChatMessage.User ||
            it is ChatMessage.ModeSwitch || it is ChatMessage.ModeChips ||
            it is ChatMessage.EntryChips
    }

internal fun minutesText(minutes: Int?): String? {
    if (minutes == null) return null
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "${h}시간 ${m}분"
        h > 0 -> "${h}시간"
        else -> "${m}분"
    }
}

/**
 * 인트로가 [ChatContract.State.introShown] 가드를 받는 이유: mid-flow면 직전 [freeze]로 이미
 * 히스토리에 있어 다시 붙이면 두 번 보인다.
 */
internal fun activeSegment(state: ChatContract.State): List<ChatMessage> = buildList {
    if (state.mode != ChatMode.None && state.chipEntered && !state.fromContext) {
        add(ChatMessage.User(state.mode.chipLabel()))
        add(ChatMessage.ModeSwitch(state.mode.chipLabel()))
    }
    when (state.mode) {
        // 온보딩에서 판정이 축하 분기로 끝나면(정원 폴백) 대화도 입력도 닫혀 강제 시트를 나갈
        // 문이 없다 — 여기서 연다.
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
                    add(ChatMessage.Ai(bdResultId, bdPickPrompt(state.pickLimit)))
                    add(ChatMessage.Confirmation)
                    add(ChatMessage.Feedback(bdResultId))
                } else {
                    // 카드 0개 = 실행할 일을 못 뽑은 턴 — 픽 카피는 카드 없는 모순 화면이라 서버의
                    // 재입력 안내를 그대로 노출한다.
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
                add(ChatMessage.Ai("ad_more", MORE_PROMPT))
                add(ChatMessage.ModeChips)
            }
        }

        ChatMode.Split -> {
            if (state.splitTarget == null && state.pickTargets.isNotEmpty()) {
                // 질문 버블은 칩 진입에만 — 진입 판정으로 열린 경우엔 entryTurns 안내가 이미
                // 히스토리에 있어 두 번 묻는 꼴이 된다.
                if (state.chipEntered) add(ChatMessage.Ai("sp_pick_prompt", SPLIT_PICK_PROMPT))
                add(ChatMessage.SplitPick)
            } else if (state.splitTarget == null) {
                // 중복 렌더 가드가 없어도 되는 이유: 대상이 생기면 SplitTargetCreated가 이 버블을
                // freeze로 얼리고 이 분기 자체가 꺼진다.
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
