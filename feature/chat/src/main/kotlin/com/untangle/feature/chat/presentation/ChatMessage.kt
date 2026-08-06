package com.untangle.feature.chat.presentation

import com.untangle.core.common.model.Importance
import kotlinx.serialization.Serializable

/** The four AI co-planning modes + idle [None] (product spec v1 §4~7 · Figma 정본 [Chat] flows). */
internal enum class ChatMode { None, BrainDump, Split, QuickAdd, WhatNow }

/**
 * 온보딩 분해 실패의 안내 단계 — **온보딩 전용**(일반 챗은 `AiFailed` + 스낵바 그대로). [Retrying]은
 * 안내 버블 + 인디케이터(자동 재시도가 곧바로 뒤따른다), [Exhausted]는 안내 버블 + [ChatMessage.HomeCta]:
 * 강제 시트를 나갈 문이 CTA 하나뿐인데 적은 한 가지는 이미 저장돼 홈에 남으므로 빈손으로 나가지 않는다.
 */
internal enum class OnboardingAiFailure { Retrying, Exhausted }

/**
 * One item in the chat transcript(= frozen history + live [activeSegment]). Rich marker는 데이터를
 * 싣지 않는다 — 화면이 현재 State를 읽어 확장한다. `@Serializable`로 scrollback이 프로세스 데스를
 * 살아남는다; 히스토리에 얼려지는 것은 비대화형 subtype뿐이라([freeze]) payload는 strings/enums다.
 */
@Serializable
internal sealed interface ChatMessage {

    /**
     * AI bubble. [id]는 **결정적**(mode + step, e.g. `"bd_intro"`) — 렌더마다 재계산되는 파생
     * 리스트여도 👍/신고 대상이 안정된 키를 갖는다. 결과 버블은 거기에 더해 턴 스코프([resultId]).
     */
    @Serializable
    data class Ai(val id: String, val text: String) : ChatMessage

    @Serializable
    data class User(val text: String) : ChatMessage

    @Serializable
    data object Typing : ChatMessage

    /** The result confirmation card: QuickAdd card / BrainDump rows / Split steps + CTA. */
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

    /** 재방문 진입 칩([ChatEntry.Refill]) — 정적 피커라 [freeze]가 히스토리에 남긴다(고른 맥락 보존). */
    @Serializable
    data class EntryChips(val canSplit: Boolean) : ChatMessage

    /**
     * 👍/👎 marker — 모드의 결과 카드 바로 아래에만(인트로·프롬프트·저장 확인 턴엔 없음 — 고정
     * 카피는 AI 답변이 아니다). [id] = 결과 버블의 턴 스코프 id.
     */
    @Serializable
    data class Feedback(val id: String) : ChatMessage

    /** 쪼개기 대상 선택 카드 marker — [ChatContract.State.pickTargets]를 단일 선택 행으로 렌더. */
    @Serializable
    data object SplitPick : ChatMessage

    /** 온보딩 완주 [홈으로 가기] CTA marker. */
    @Serializable
    data object HomeCta : ChatMessage
}

/**
 * One AI-suggested task card. [id]는 턴 스코프 키([cardId]) — per-card 상태(draft/체크/편집 시트)가
 * 턴을 넘어 새지 않는다. [order]는 Split의 1-based 단계 번호(배열 순서 = 실행 순서).
 * [dueDate]·[dueTime]·[reminderMinutesBefore]·[sourceExcerpt]는 **서버 메타데이터 carry** — 그리지도
 * 편집하지도 않고 담기까지 원본 그대로 실어 나른다(체크·정렬·편집이 전부 카드 단위라 "그 카드의
 * 서버 값"이 여기 말고는 남을 곳이 없다; `ChatViewModel.onCommit`이 draft 편집값과 합쳐 저장).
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

/** Per-card 연필 편집값 — 저장 시 커밋된다(없으면 AI 카드 값 폴백, [ChatContract.State.effectiveDraft]). */
internal data class CardDraft(
    val title: String,
    val memo: String,
    val importance: com.untangle.core.common.model.Importance,
    val minutes: Int?,
)

/** WhatNow "지금 할 일" 추천 — [taskTitle] null = 서버가 지목을 거절(이유만 표시). */
internal data class WhatNowRecommendation(
    val taskTitle: String?,
    val reason: String,
    val firstStep: String?,
)

/** 모드별 칩 라벨 — 칩 행과 echo 버블·"✨ 모드 전환" 라벨이 공유하는 단일 출처(어긋날 수 없다). */
internal fun ChatMode.chipLabel(): String = when (this) {
    ChatMode.None -> ""
    ChatMode.QuickAdd -> "할 일 추가"
    ChatMode.BrainDump -> "할 일 쏟아내기"
    ChatMode.WhatNow -> "지금 한 개 정하기"
    ChatMode.Split -> "쪼개기"
}

internal const val GREETING_ID = "greeting"

/** 인사 버블 **시드** 카피 — 렌더 카피는 항상 [greetingText]가 결정하므로 그 "이름 없음" 값과 일치시켜 둔다. */
internal const val GREETING_TEXT =
    "안녕하세요!\nAI 어시스턴트 탱글이에요"

/**
 * 인사 버블 렌더 카피 — **렌더 시점 치환**: 히스토리 시드는 불변, 표시만 바꾼다(이름이 비동기로 늦게
 * 도착해도 반영·히스토리 재작성 없음 = append-only 보존). 개행(`\n`)은 카피의 일부다.
 */
internal fun greetingText(userName: String?): String =
    if (userName.isNullOrBlank()) {
        GREETING_TEXT
    } else {
        "안녕하세요. ${userName} 님!\nAI 어시스턴트 탱글이에요"
    }

/* Fixed prompt copy — 스크립트 프레이밍 버블(AI 답변이 아니라 👍/👎 미부착; 결과 버블/카드만 AI). */
internal const val BD_INTRO = "오늘 해야하는 일들을 모두 말씀해주세요.\n제가 정리해드릴게요"

/** BD 인트로 버블 id — 진입 재판정이 복원된 스크롤백에서 이 턴을 찾아 재노출을 막는다. */
internal const val BD_INTRO_ID = "bd_intro"
internal const val AD_INTRO = "해야 할 일을 한 문장으로 입력하면 제목과 예상 시간을 자동으로 정리해드릴게요 :)"
internal const val CV_INTRO = "지금 상황을 편하게 말해주세요. 새로 생긴 일이나 막히는 상황도 좋아요."
internal const val SP_WRITE_PROMPT = "쪼개고 싶은 일을 작성해주세요"
internal const val MORE_PROMPT = "더 필요한 일이 있으신가요?"
internal const val SAVE_LABEL = "저장하기"

/* BD 플로우 카피(Figma "Brain dump" 413:11443 · "Break down" 413:11585) — 일반 챗·온보딩 공용. */

/**
 * BD 결과 버블 — 서버 assistantText는 reveal 트리거로만 쓰고 카피는 스크립트다. 묻는 개수는 이
 * 세션의 상한이어야 한다: 상수 3으로 두면 바로 아래 [pickLimitNotice] 캡션과 서로를 반박한다.
 * 0이면 고르라고 묻지 않는다(고를 수 있는 수가 없는데 질문만 남으면 고장으로 읽힌다) — 이유는
 * 캡션이 말하므로 되풀이하지 않는다. 개행은 카피의 일부다.
 */
internal fun bdPickPrompt(limit: Int): String =
    if (limit <= 0) {
        "오늘 할 일을 정리해봤어요."
    } else {
        "오늘 할 일을 정리해봤어요.\n오늘 반드시 끝낼 ${limit}가지를 골라볼까요?"
    }

/** BD 확정 CTA + 저장 echo 라벨(버튼·말풍선 일치). [n]=0(비활성)이면 [SAVE_LABEL] 폴백. */
internal fun startLabel(n: Int): String = if (n > 0) "${n}가지 저장하기" else SAVE_LABEL

/**
 * BD 카드 픽 상한 안내 — 카드 내 캡션(스낵바 금지). 상한이 세션마다 달라 함수다. 0이면 "몇 개까지"가
 * 아니라 오늘 정원이 이미 찼다는 사실을 말한다(고를 수 있는 수가 없다).
 */
internal fun pickLimitNotice(limit: Int): String =
    if (limit <= 0) {
        "오늘 할 일 ${BD_PICK_LIMIT}개가 이미 정해져 있어요"
    } else {
        "오늘 끝낼 일은 ${limit}개까지만 고를 수 있어요"
    }

internal fun bdSavedText(n: Int): String = "오늘 할 ${n}가지 일을 저장했어요."

internal const val SPLIT_PICK_PROMPT = "이 중에 더 작게 나눠보고 싶은 일이 있나요?"

internal const val SPLIT_PICK_CTA = "세분화하기"

/** Split-pick 스킵 텍스트 버튼 + 그 echo — 일반 챗 전용(온보딩 미노출). */
internal const val SPLIT_SKIP_LABEL = "아직 없어"

/* 재방문 진입 카피 — 인사 다음에 오늘 상황을 되짚는 안내 버블. 개행(`\n`)은 카피의 일부다. */

/**
 * [ChatEntry.Refill] 안내. 남은 할 일 제목을 나열하지 않는다(방금 홈에서 보고 온 목록) — 물을 것은
 * "몇 개를 더 고를지"뿐. [allDone]일 때만 한 줄을 덧붙여 선택지가 [쏟아내기] 하나뿐인 이유를 짚는다.
 */
internal fun refillPrompt(remaining: Int, allDone: Boolean): String {
    val ask = "오늘 끝낼 일 ${remaining}개를 더 골라볼까요?"
    return if (allDone) "지금까지 정한 일은 모두 끝냈어요.\n$ask" else ask
}

internal const val SPLIT_ONLY_PROMPT =
    "오늘 할 일은 이미 다 정해졌어요.\n이 중에 더 작게 나눠보고 싶은 일이 있나요?"

internal const val ALL_DONE_PROMPT =
    "오늘 할 일을 모두 끝냈어요!\n푹 쉬다가 내일 다시 만나요."

/**
 * 진입 분기가 히스토리에 얹는 안내 턴 — 진입 직후와 저장/스킵 직후가 **같은 함수**를 써서 안내가
 * 갈라질 수 없다. [ChatEntry.FreshStart]가 빈 이유: BD 인트로는 [activeSegment]의 `bd_intro` 경로가
 * 이미 그린다 — 여기서 더 붙이면 안내가 두 번 나온다([ChatEntry.Standard]는 정책 미개입이라 빈 것).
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

/* 진입 안내 버블 id — 고정 프레이밍 문구라 턴 스코프가 아니다(피드백이 붙지 않는다). */
internal const val ENTRY_REFILL_ID = "entry_refill"
internal const val ENTRY_SPLIT_ID = "entry_split"
internal const val ENTRY_ALL_DONE_ID = "entry_all_done"
internal const val CAP_REJECT_ID = "cap_reject"

/**
 * Write-first 쪼개기가 정원에 막혔을 때의 안내 — **저장하지 않았다는 사실만** 말한다: 이유와 다음
 * 초대는 곧이어 붙는 재판정 안내([SPLIT_ONLY_PROMPT] 등)가 한다(같은 말을 두 버블이 하지 않게).
 */
internal const val SPLIT_TARGET_REJECTED_NOTICE = "오늘은 자리가 없어 저장하지 않았어요."

/** 온보딩 인사 버블 — 카피는 일반 인사와 같고 id만 달라 온보딩 시드와 구분된다. */
internal const val ONB_GREETING_ID = "onb_greeting"
internal const val ONB_GREETING_TEXT = GREETING_TEXT

/**
 * 온보딩 첫 질문 — write-first 쪼개기의 대상을 묻는다. 같은 단계의 일반 챗 카피([SP_WRITE_PROMPT])와
 * **id를 나눈다**: 사용자는 아직 "쪼개기"라는 말을 모르고, 한 id에 두 카피가 실리면 얼려진 히스토리가
 * 어느 문장이었는지 잃는다.
 */
internal const val ONB_ASK_ID = "onb_ask"
internal const val ONB_ASK_TEXT = "오늘 꼭 끝내고 싶은 일 한 가지는 무엇인가요?"

// TODO(디자인 카피): 온보딩 실패·완주 버블 문구는 임시본(#131 당시 디자인 정본 부재) — 확정 카피 도착 시 교체.
internal const val ONB_AI_FAILED_ID = "onb_ai_failed"
internal const val ONB_AI_FAILED_TEXT = "불러오기를 실패했어요"

internal const val ONB_DONE_TEXT = "좋아요, 오늘의 준비는 끝났어요! 이제 홈에서 하나씩 시작해볼까요?"

internal const val HOME_CTA_LABEL = "홈으로 가기"

/** 렌더 시점에 [greetingText]로 카피가 치환되는 인사 버블 id — 일반·온보딩 둘 다(온보딩 인사에도 이름). */
internal val GREETING_IDS: Set<String> = setOf(GREETING_ID, ONB_GREETING_ID)

/** [Ai] 버블의 표시 카피 — 인사([GREETING_IDS])면 개인화, 그 외 원문. 순수 함수(Composable 없이 테스트). */
internal fun ChatMessage.Ai.displayText(userName: String?): String =
    if (id in GREETING_IDS) greetingText(userName) else text

internal const val BD_RESULT_BASE = "bd_result"
internal const val AD_RESULT_BASE = "ad_result"
internal const val SP_TURN_BASE = "sp_turn"
internal const val CV_RESULT_BASE = "cv_result"

/**
 * 결과 AI 버블의 **턴 스코프 id** = `"<base>#<turnSeq>"` — 결정적([activeSegment]가 렌더마다
 * 재계산되는 순수 파생이라 난수·시각 불가)·턴 중 불변(👍 유지)·턴 간 상이(고정이면 새 턴이 직전
 * 턴의 👍를 물려받는다). 결과 버블과 짝 [ChatMessage.Feedback]은 [activeSegment]가 지역 변수
 * 하나로 묶어 같은 호출 결과를 공유한다(어긋날 수 없게).
 */
internal fun resultId(base: String, turnSeq: Int): String = "$base#$turnSeq"

/**
 * 결과 **카드** id = `"<prefix><index>#<turnSeq>"`([resultId] 재사용 — 포맷 단일화). 카드 id는
 * draft·체크·편집 시트의 키다: 턴마다 재사용되면(`"sp0"`) `copy`로 이어지는 경로에서 직전 턴의
 * 편집값이 새 턴의 같은 인덱스 카드에 붙는다 — 턴 스코프가 그 매칭을 원천 차단한다.
 */
internal fun cardId(prefix: String, index: Int, turnSeq: Int): String =
    resultId("$prefix$index", turnSeq)

/** Leading turn: 인사 한 줄뿐(칩 시드 없음) — 다음은 [entryTurns] 안내(판정 전 한 프레임은 인사만). */
internal fun greetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(GREETING_ID, GREETING_TEXT),
)

/** 온보딩의 **유일한** 시드: 인사 1버블, 칩 없음 — BD 인트로는 [activeSegment]의 `bd_intro` 경로가 그린다. */
internal fun onboardingGreetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT),
)

/**
 * Freeze the current segment into history: 비대화형 턴만 남기고 live marker를 떨군다 — 얼려진
 * 마커가 새 State를 읽어 재확장되는 것을 막는 장치. 새 세그먼트 시작마다 reduce가 부른다.
 * EntryChips/ModeChips가 보존되는 이유: 정적 피커라 히스토리에 남아도 재확장되지 않는다.
 */
internal fun ChatContract.State.freeze(): List<ChatMessage> =
    history + activeSegment(this).filter {
        it is ChatMessage.Ai || it is ChatMessage.User ||
            it is ChatMessage.ModeSwitch || it is ChatMessage.ModeChips ||
            it is ChatMessage.EntryChips
    }

/** Plain "N분" / "N시간 M분" time text for a card row/field (Figma "60분" — no "예상" prefix). Null when unknown. */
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
 * Pure reducer: builds the **current mode segment** which [ChatContract.State.messages] appends to
 * history. Deterministic(같은 state → 같은 리스트)이라 렌더마다 안전하게 재계산된다. 프레이밍
 * 프롬프트는 스크립트, 결과 버블/카드는 실 AI 응답. 칩 진입([ChatContract.State.chipEntered])만
 * 칩 echo + "✨ 모드 전환" 라벨을 붙이고, 인트로는 [ChatContract.State.introShown] 가드를 받는다 —
 * mid-flow면 직전 [freeze]로 인트로가 이미 히스토리에 있어 다시 붙이면 두 번 보인다.
 */
internal fun activeSegment(state: ChatContract.State): List<ChatMessage> = buildList {
    if (state.mode != ChatMode.None && state.chipEntered && !state.fromContext) {
        add(ChatMessage.User(state.mode.chipLabel()))
        add(ChatMessage.ModeSwitch(state.mode.chipLabel()))
    }
    when (state.mode) {
        // Idle: 인사는 history에 있다. 단 온보딩에서 판정이 축하 분기로 끝나면(정원 폴백) 대화도
        // 입력도 닫혀 강제 시트를 나갈 문이 없다 — 여기서 연다.
        ChatMode.None -> if (state.onboarding && state.entry == ChatEntry.AllDone) {
            add(ChatMessage.HomeCta)
        }

        ChatMode.BrainDump -> {
            if (!state.introShown) add(ChatMessage.Ai(BD_INTRO_ID, BD_INTRO))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) add(ChatMessage.Typing)
            if (state.assistantText != null) {
                // 결과 버블 ↔ Feedback 마커가 같은 턴 스코프 id를 공유한다.
                val bdResultId = resultId(BD_RESULT_BASE, state.turnSeq)
                if (state.resultCards.isNotEmpty()) {
                    add(ChatMessage.Ai(bdResultId, bdPickPrompt(state.pickLimit)))
                    add(ChatMessage.Confirmation)
                    add(ChatMessage.Feedback(bdResultId))
                } else {
                    // 카드 0개 = 실행할 일을 못 뽑은 턴 — 픽 카피("…골라볼까요?")면 카드 없는 모순
                    // 화면이라 서버의 재입력 안내를 그대로 노출한다(resultVisible=false로 남아
                    // 입력바 재전송이 새 dump를 시작한다).
                    add(ChatMessage.Ai(bdResultId, state.assistantText))
                }
            }
            if (state.committed) {
                // 저장 후: echo → 저장 확인 → 쪼개기 질문 → 선택 카드. "더 필요한 일"·ModeChips는
                // 이 분기에 없다 — 스킵([아직 없어], 일반 챗)이 SplitSkipped로 그 턴을 만든다.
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
                // 대상 고르기 단계: 오늘의 후보가 있으면 write-first 대신 선택 카드(같은 일을 다시
                // 적게 하지 않는다). 질문 버블은 칩 진입에만 — 진입 판정으로 열린 경우엔 entryTurns
                // 안내가 이미 히스토리에 있어 두 번 묻는 꼴이 된다.
                if (state.chipEntered) add(ChatMessage.Ai("sp_pick_prompt", SPLIT_PICK_PROMPT))
                add(ChatMessage.SplitPick)
            } else if (state.splitTarget == null) {
                // 온보딩은 "쪼갤 일"이 아니라 "오늘 끝낼 한 가지"를 묻는다 — 같은 write-first 단계지만
                // 사용자가 아직 쪼개기라는 말을 모른다. 중복 렌더 가드는 불필요: 대상이 생기면
                // SplitTargetCreated가 이 버블을 freeze로 얼리고 이 분기 자체가 꺼진다.
                if (state.onboarding) add(ChatMessage.Ai(ONB_ASK_ID, ONB_ASK_TEXT))
                else add(ChatMessage.Ai("sp_write_prompt", SP_WRITE_PROMPT))
            } else {
                // echo·답변된 질문은 리듀서가 얼려 두므로 live 세그먼트는 현재 AI 턴뿐이다.
                // 분해 실패 안내 — 재시도 중이면 아래 인디케이터가, 소진됐으면 아래 CTA가 뒤따른다.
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
                // 대화가 더 못 나아간다 — 적은 한 가지는 이미 저장돼 홈에 남으므로 나가는 문을 연다.
                if (state.onboardingFailure == OnboardingAiFailure.Exhausted) {
                    add(ChatMessage.HomeCta)
                }
                if (state.committed) {
                    add(ChatMessage.User(SAVE_LABEL))
                    add(ChatMessage.Ai("sp_saved", "'${state.splitTarget}' 할 일에 ${state.savedCount}가지의 하위 항목을 추가했어요."))
                    if (state.onboarding) {
                        // 온보딩 완주: 홈 CTA로 종결 — "더 필요한 일"·모드 칩 미노출.
                        add(ChatMessage.Ai("onb_done", ONB_DONE_TEXT))
                        add(ChatMessage.HomeCta)
                    }
                    // 일반 챗은 여기서 끝맺지 않는다 — 저장 직후 재판정(EntryResolved)이 다음 안내를
                    // 붙인다.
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

/** Report 본문 직렬화 — 텍스트 턴만, 신고 대상 라인은 `"[신고 대상] "` 프리픽스, 마커류 생략. 순수 함수. */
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
