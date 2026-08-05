package com.untangle.feature.chat.presentation

import com.untangle.core.common.model.Importance
import kotlinx.serialization.Serializable

internal enum class ChatMode { None, BrainDump, Split, QuickAdd, WhatNow }

/**
 * Rich marker는 데이터를 싣지 않는다 — 화면이 현재 State를 읽어 확장한다. `@Serializable`이라
 * scrollback이 프로세스 데스를 살아남는다.
 */
@Serializable
internal sealed interface ChatMessage {

    /** [id]는 **결정적** — 렌더마다 재계산되는 파생 리스트여도 👍/신고 대상이 안정된 키를 갖는다. */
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

    @Serializable
    data class ModeSwitch(val label: String) : ChatMessage

    /** 더 이상 시드되지 않지만 남겨 둔다 — 도달 불가가 된 저장 후 분기와 옛 히스토리 JSON이 참조한다. */
    @Serializable
    data object ModeChips : ChatMessage

    /** 정적 피커라 [freeze]가 히스토리에 남긴다(재확장되지 않는다). */
    @Serializable
    data class EntryChips(val canSplit: Boolean) : ChatMessage

    /**
     * 모드의 **결과 카드 바로 아래에만** 붙는다 — 인트로·프롬프트·저장 확인은 고정 카피라 AI 답변이
     * 아니다. [id] = 결과 버블의 턴 스코프 id.
     */
    @Serializable
    data class Feedback(val id: String) : ChatMessage

    @Serializable
    data object SplitPick : ChatMessage

    @Serializable
    data object HomeCta : ChatMessage
}

/**
 * [id]는 턴 스코프 키([cardId]) — per-card 상태(draft/체크/편집 시트)가 턴을 넘어 새지 않는다.
 * [dueDate]·[dueTime]·[reminderMinutesBefore]·[sourceExcerpt]는 그리지도 편집하지도 않는 **서버
 * 메타데이터 carry** — 담기까지 원본 그대로 실어 나른다(그 카드의 서버 값이 여기 말고 남을 곳이 없다).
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

/** [taskTitle] null = 서버가 지목을 거절(이유만 표시). */
internal data class WhatNowRecommendation(
    val taskTitle: String?,
    val reason: String,
    val firstStep: String?,
)

/** 칩 행·echo 버블·모드 전환 라벨이 공유하는 단일 출처(어긋날 수 없게). */
internal fun ChatMode.chipLabel(): String = when (this) {
    ChatMode.None -> ""
    ChatMode.QuickAdd -> "할 일 추가"
    ChatMode.BrainDump -> "할 일 쏟아내기"
    ChatMode.WhatNow -> "지금 한 개 정하기"
    ChatMode.Split -> "쪼개기"
}

internal const val GREETING_ID = "greeting"

/** 시드 카피 — 렌더 카피는 항상 [greetingText]가 정하므로 그 "이름 없음" 값과 일치시켜 둔다. */
internal const val GREETING_TEXT =
    "안녕하세요!\nAI 어시스턴트 탱글이에요"

/**
 * **렌더 시점 치환** — 히스토리 시드는 불변이고 표시만 바꾼다(이름이 늦게 도착해도 반영되고
 * 히스토리를 다시 쓰지 않는다 = append-only 보존). 개행은 카피의 일부다.
 */
internal fun greetingText(userName: String?): String =
    if (userName.isNullOrBlank()) {
        GREETING_TEXT
    } else {
        "안녕하세요. ${userName} 님!\nAI 어시스턴트 탱글이에요"
    }

/* 스크립트 프레이밍 버블 — AI 답변이 아니라 👍/👎가 붙지 않는다(결과 버블·카드만 AI). */
internal const val BD_INTRO = "오늘 해야하는 일들을 모두 말씀해주세요.\n제가 정리해드릴게요"

/** 진입 재판정이 복원된 스크롤백에서 이 턴을 찾아 재노출을 막는다. */
internal const val BD_INTRO_ID = "bd_intro"
internal const val AD_INTRO = "해야 할 일을 한 문장으로 입력하면 제목과 예상 시간을 자동으로 정리해드릴게요 :)"
internal const val CV_INTRO = "지금 상황을 편하게 말해주세요. 새로 생긴 일이나 막히는 상황도 좋아요."
internal const val SP_WRITE_PROMPT = "쪼개고 싶은 일을 작성해주세요"
internal const val MORE_PROMPT = "더 필요한 일이 있으신가요?"
internal const val SAVE_LABEL = "저장하기"

/**
 * 서버 assistantText는 reveal 트리거로만 쓰고 카피는 스크립트다. 묻는 개수는 이 세션의 상한이어야
 * 한다 — 상수로 두면 바로 아래 [pickLimitNotice] 캡션과 서로를 반박한다. 0이면 고를 수 있는 수가
 * 없으므로 아예 묻지 않는다(이유는 캡션이 말한다).
 */
internal fun bdPickPrompt(limit: Int): String =
    if (limit <= 0) {
        "오늘 할 일을 정리해봤어요."
    } else {
        "오늘 할 일을 정리해봤어요.\n오늘 반드시 끝낼 ${limit}가지를 골라볼까요?"
    }

/** 확정 CTA와 저장 echo 말풍선이 같은 라벨을 쓴다. */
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
 * 진입 직후와 저장/스킵 직후가 **같은 함수**를 써서 안내가 갈라질 수 없다. [ChatEntry.FreshStart]가
 * 빈 이유 — BD 인트로는 [activeSegment]의 `bd_intro` 경로가 이미 그려서, 여기서 더 붙이면 두 번 나온다.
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

/* 고정 프레이밍 문구라 턴 스코프 id가 아니다(피드백이 붙지 않는다). */
internal const val ENTRY_REFILL_ID = "entry_refill"
internal const val ENTRY_SPLIT_ID = "entry_split"
internal const val ENTRY_ALL_DONE_ID = "entry_all_done"
internal const val CAP_REJECT_ID = "cap_reject"

/** **저장하지 않았다는 사실만** 말한다 — 이유와 다음 초대는 곧이어 붙는 재판정 안내가 한다. */
internal const val SPLIT_TARGET_REJECTED_NOTICE = "오늘은 자리가 없어 저장하지 않았어요."

/** 카피는 일반 인사와 같고 id만 다르다(온보딩 시드 구분용). */
internal const val ONB_GREETING_ID = "onb_greeting"
internal const val ONB_GREETING_TEXT = GREETING_TEXT

// TODO(디자인 카피): 온보딩 완주 버블 문구는 임시본(#131 당시 디자인 정본 부재) — 확정 카피 도착 시 교체.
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
 * 세 조건을 동시에 만족해야 한다 — 결정적([activeSegment]가 렌더마다 재계산되는 순수 파생이라
 * 난수·시각을 쓸 수 없다) · 턴 중 불변(👍 유지) · 턴 간 상이(고정이면 새 턴이 직전 턴의 👍를 물려받는다).
 */
internal fun resultId(base: String, turnSeq: Int): String = "$base#$turnSeq"

/**
 * 카드 id는 draft·체크·편집 시트의 키다 — 턴마다 재사용되면(`"sp0"`) `copy`로 이어지는 경로에서
 * 직전 턴의 편집값이 새 턴의 같은 인덱스 카드에 붙는다. 턴 스코프가 그 매칭을 원천 차단한다.
 */
internal fun cardId(prefix: String, index: Int, turnSeq: Int): String =
    resultId("$prefix$index", turnSeq)

internal fun greetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(GREETING_ID, GREETING_TEXT),
)

/** 온보딩의 **유일한** 시드 — BD 인트로는 [activeSegment]의 `bd_intro` 경로가 그린다. */
internal fun onboardingGreetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT),
)

/**
 * 비대화형 턴만 남기고 live marker를 떨군다 — 얼려진 마커가 새 State를 읽어 재확장되는 것을 막는
 * 장치다. 칩 마커가 살아남는 이유는 정적 피커라 재확장되지 않기 때문.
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
 * 순수 함수 — 같은 state면 같은 리스트라 렌더마다 안전하게 재계산된다. 인트로가 [introShown] 가드를
 * 받는 이유는 mid-flow일 때 직전 [freeze]로 인트로가 이미 히스토리에 있어 두 번 보이기 때문.
 */
internal fun activeSegment(state: ChatContract.State): List<ChatMessage> = buildList {
    if (state.mode != ChatMode.None && state.chipEntered && !state.fromContext) {
        add(ChatMessage.User(state.mode.chipLabel()))
        add(ChatMessage.ModeSwitch(state.mode.chipLabel()))
    }
    when (state.mode) {
        ChatMode.None -> Unit // Idle: 인사는 history에 있다.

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
                    // 카드 0개인 턴에 픽 카피를 쓰면 "골라볼까요?" 아래 고를 것이 없는 모순 화면이
                    // 된다 — 서버의 재입력 안내를 그대로 노출한다.
                    add(ChatMessage.Ai(bdResultId, state.assistantText))
                }
            }
            if (state.committed) {
                // "더 필요한 일"·ModeChips는 이 분기에 없다 — 스킵([아직 없어])이 그 턴을 만든다.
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
                // 진입점이 은퇴해 도달 불가한 분기 — 모드 코드는 유지한다.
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
                add(ChatMessage.Ai("sp_write_prompt", SP_WRITE_PROMPT))
            } else {
                // echo·답변된 질문은 리듀서가 얼려 두므로 live 세그먼트엔 현재 AI 턴만 남는다.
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
                if (state.committed) {
                    add(ChatMessage.User(SAVE_LABEL))
                    add(ChatMessage.Ai("sp_saved", "'${state.splitTarget}' 할 일에 ${state.savedCount}가지의 하위 항목을 추가했어요."))
                    if (state.onboarding) {
                        add(ChatMessage.Ai("onb_done", ONB_DONE_TEXT))
                        add(ChatMessage.HomeCta)
                    }
                    // 일반 챗은 여기서 끝맺지 않는다 — 저장 직후 재판정이 다음 안내를 붙인다.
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
                // 진입점이 은퇴해 도달 불가 — QuickAdd 분기와 같은 이유.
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
