package com.untangle.feature.chat.presentation

import com.untangle.core.common.model.Importance
import com.untangle.feature.chat.domain.model.SavedTodo
import kotlinx.serialization.Serializable

/**
 * The four AI co-planning **modes** the Chat overlay offers (product spec v1 §4~7 · Figma 정본 [Chat]
 * flows) plus the idle [None] state. Each mode drives a **real backend AI conversation** (#120): the
 * result bubbles/cards come from the AI service (feature `data/`). Only the fixed framing copy
 * (greeting / mode intros / 저장 labels) is client-owned static text, not an AI answer; 저장/담기
 * persists the result cards as real todos (#84). Feature-local, `internal`.
 *
 * - [QuickAdd] 할 일 추가 (§6, Figma 127:7487): one sentence → single task card (제목·중요도·예상시간) → 저장.
 * - [BrainDump] 할 일 쏟아내기 (§4, Figma 118:1446~127:6124): free dump → candidate cards → 저장.
 * - [WhatNow] 지금 한 개 정하기 (§7): situation → one "now" pick + reason → 저장(최상위 할일로 담기).
 * - [Split] 쪼개기 (§5, Figma 196:20213~196:22744): write the task to split (or context target) →
 *   schedule question → ordered step cards (드래그 핸들 + 연필 수정) → 저장.
 */
internal enum class ChatMode { None, BrainDump, Split, QuickAdd, WhatNow }

/**
 * One item in the chat transcript. The visible list ([ChatContract.State.messages]) is the
 * append-only [ChatContract.State.history] (frozen non-interactive turns) followed by the current
 * mode's [activeSegment] (#9). The rich markers ([Confirmation]/[WhatNowPick]/[Typing])
 * carry no data — the screen expands them by reading the current [ChatContract.State]. The greeting
 * is the transcript's leading turn ([greetingHistory]), followed by the entry-policy turns
 * ([entryTurns], #148). Feature-local, `internal`.
 *
 * `@Serializable` (sealed → closed polymorphism, no SerializersModule needed) so the scrollback
 * ([ChatContract.State.history]) survives process death via `SavedStateHandle` (#9). Only the
 * non-interactive subtypes ([Ai]/[User]/[ModeSwitch]/[ModeChips]) are ever frozen into history, so
 * the payload is strings/enums only.
 */
@Serializable
internal sealed interface ChatMessage {

    /**
     * AI co-planner bubble (left-aligned, white speech bubble with a sharp top-start corner, #100).
     * Carries a **deterministic** [id] (mode + step, e.g. `"bd_intro"`) so the result card's [Feedback]
     * marker keys off a stable value even though the transcript is a derived list ([activeSegment])
     * recomputed on every render — the thumbs-up set + report target key off this [id].
     *
     * **결과 버블**의 id는 거기에 더해 **턴 스코프**다 — `"bd_result#3"`처럼 [resultId]가
     * [ChatContract.State.turnSeq]를 붙인다(#131 후속): 고정 문자열이면 같은 세션의 다음 턴이 직전
     * 턴의 👍/신고 대상을 그대로 물려받는다. 고정 프롬프트 버블(인트로·저장 확인 등)은 피드백이
     * 붙지 않으므로 base 문자열 그대로다.
     */
    @Serializable
    data class Ai(val id: String, val text: String) : ChatMessage

    /** User bubble (right-aligned, `primary.normal` violet with a sharp bottom-end corner). */
    @Serializable
    data class User(val text: String) : ChatMessage

    /** Animated "…" typing indicator bubble (Figma chat typing dots). Never frozen into history. */
    @Serializable
    data object Typing : ChatMessage

    /** The result confirmation card: QuickAdd card / BrainDump rows / Split steps + CTA (§0.4). */
    @Serializable
    data object Confirmation : ChatMessage

    /** WhatNow "지금 할 일" pick card + reason + 저장 / 다시 작성하기 (§7). */
    @Serializable
    data object WhatNowPick : ChatMessage

    /** "✨ {label} 모드 전환" label shown right after a mode chip is picked (Figma 189:13470). */
    @Serializable
    data class ModeSwitch(val label: String) : ChatMessage

    /**
     * The four mode chips (greeting picker + post-save "더 필요한 일" re-picker, #6). Frozen into
     * history.
     *
     * **진입점 은퇴 (#148)** — 4모드 picker는 더 이상 시드되지 않는다(재방문 진입은 개수로 자동
     * 판정). 마커 자체는 남겨 둔다: 도달 불가가 된 QuickAdd/WhatNow 저장 후 분기가 아직 참조하고,
     * 프로세스 데스로 복원되는 옛 히스토리 JSON에도 들어 있을 수 있다.
     */
    @Serializable
    data object ModeChips : ChatMessage

    /**
     * 재방문 진입 칩 (#148, [ChatEntry.Refill]) — 오늘 할 일이 1~2개 남았을 때 안내 버블 아래에
     * 붙는 **2개짜리** 선택지: [쏟아내기] + ([canSplit]이면) [쪼개기]. 4모드 picker를 대체한다.
     *
     * 정적 피커라 [freeze]가 히스토리에 남긴다([ModeChips]와 동일 취급) — 눌러서 모드로 넘어간 뒤
     * 위로 스크롤하면 "여기서 이걸 골랐다"는 맥락이 그대로 보인다.
     *
     * @param canSplit 쪼갤 대상(미완료 할 일)이 있어 [쪼개기] 칩을 함께 띄우는가.
     */
    @Serializable
    data class EntryChips(val canSplit: Boolean) : ChatMessage

    /**
     * Split **question-turn** reply chips [#120] — the AI asked a clarifying question, so this marker
     * renders [ChatContract.State.splitOptions] as tappable chips (a picked chip continues the
     * decompose). Only on a question turn (items==null); never frozen into history.
     */
    @Serializable
    data object SplitOptions : ChatMessage

    /**
     * 👍/👎 feedback marker (#4) — appended once **directly under a mode's result card** (keyed to
     * that result's **턴 스코프** AI [id], e.g. `"bd_result#3"` — [resultId], #131 후속), so a new turn
     * never inherits the previous turn's thumbs-up; feedback shows on the substantive AI answer only,
     * not on intros / prompts / saved / "더 필요한 일" turns (#117). Never frozen into history (only the
     * live segment shows it).
     */
    @Serializable
    data class Feedback(val id: String) : ChatMessage

    /**
     * Split-pick card marker (#131) — renders [ChatContract.State.pickTargets] as single-select rows
     * + [세분화하기] (+ [아직 없어] when not onboarding). 후보는 두 출처에서 온다: BrainDump 저장
     * 직후의 방금 저장한 항목들, 그리고 재방문 진입([ChatEntry.SplitOnly]/[ChatEntry.Refill]의
     * [쪼개기])의 오늘 미완료 할 일 (#148). Live marker: [freeze] drops it (like [Confirmation]), so a
     * confirmed pick / skip leaves only the text turns in history.
     */
    @Serializable
    data object SplitPick : ChatMessage

    /**
     * Onboarding-done CTA marker (#131) — the [홈으로 가기] button under the onb_done bubble after
     * the onboarding split saves. Live marker, never frozen into history.
     */
    @Serializable
    data object HomeCta : ChatMessage
}

/**
 * One AI-suggested task card in the confirmation card [#120]. The AI service fills [title], [memo],
 * [importance] and [estimateMinutes] (mapped from the server `TaskDraft`). For [ChatMode.Split] the
 * [order] carries the 1-based step number (배열 순서 = 실행 순서). The [id] is a **턴 스코프** key
 * (`"<mode><index>#<turnSeq>"` — [cardId], #131 후속) so the per-card state (drafts / checks / open
 * edit sheet) can never bleed from one turn into the next. Feature-local, `internal`.
 *
 * **서버 메타데이터 carry** (#157): [dueDate]·[dueTime]·[reminderMinutesBefore]·[sourceExcerpt]는 화면에
 * 그리지도, 사용자가 편집하지도 않는다([CardDraft] 대상 아님) — 카드가 담기까지 **원본 그대로 실어
 * 나르는** 값이다(`ChatViewModel.onCommit`이 편집값[draft]과 이 원본값을 합쳐 `CommittedTask`를 만든다).
 * 카드에 두는 이유는 체크·정렬·편집이 전부 카드 단위라 "그 카드의 서버 값"이 여기 말고는 남을 곳이 없기
 * 때문이다.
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

/**
 * The user's per-card edits in the confirmation card (§0.4 수정). The corner 연필 opens an edit sheet
 * that edits title (+ memo + importance + estimate for QuickAdd/BrainDump; title only for Split
 * steps), and 저장 persists these values ([ChatViewModel] → `CommittedTask`). A card with no draft
 * falls back to the scripted card (see [ChatContract.State.effectiveDraft]). Feature-local.
 */
internal data class CardDraft(
    val title: String,
    val memo: String,
    val importance: com.untangle.core.common.model.Importance,
    val minutes: Int?,
)

/**
 * The single "지금 할 일" recommendation for the WhatNow flow [#120] (§7 — pick + reason + first step).
 * [taskTitle] is null when the server declined to pick a "now" task (the card then shows the reason
 * only). Mapped from the suggest call's `nowTask`.
 */
internal data class WhatNowRecommendation(
    val taskTitle: String?,
    val reason: String,
    val firstStep: String?,
)

/**
 * The chip label for each mode — the single source of truth shared by the greeting/re-pick chips
 * ([com.untangle.feature.chat.presentation.component.ModeChipsRow]) and the mode-entry echo bubble +
 * "✨ 모드 전환" label in [activeSegment], so the two can never drift (Figma 189:13470).
 */
internal fun ChatMode.chipLabel(): String = when (this) {
    ChatMode.None -> ""
    ChatMode.QuickAdd -> "할 일 추가"
    ChatMode.BrainDump -> "할 일 쏟아내기"
    ChatMode.WhatNow -> "지금 한 개 정하기"
    ChatMode.Split -> "쪼개기"
}

/** Deterministic id of the leading greeting AI bubble ([greetingHistory]). */
internal const val GREETING_ID = "greeting"

/**
 * 인사 버블 **시드** 카피 (#131 후속 카피 개정 — 2줄, 이름 없는 형태). 실제 렌더 카피는 항상
 * [greetingText]가 결정하므로 이 상수는 "이름이 아직 안 왔을 때의 값"과 일치시켜 둔다.
 */
internal const val GREETING_TEXT =
    "안녕하세요!\nAI 어시스턴트 탱글이에요"

/**
 * 인사 버블 카피 (#129 이름 개인화 · #131 후속 카피 개정) — 저장된 이름이 있으면
 * "안녕하세요. {이름} 님!\nAI 어시스턴트 탱글이에요", 없으면 [GREETING_TEXT] 그대로. 개행(`\n`)은
 * 카피의 일부다(Compose `Text`가 그대로 개행 렌더).
 *
 * **렌더 시점 치환**이다: 히스토리에는 여전히 [GREETING_ID]/[ONB_GREETING_ID] + 시드 텍스트가
 * 실리고([greetingHistory]·[onboardingGreetingHistory] 불변 — 구조/seed 방식 유지),
 * `ChatMessageItem`이 인사 버블([GREETING_IDS])만 이 함수로 카피를 바꿔 그린다 — 이름이 인사 시드
 * 이후(비동기 DataStore 로드)에 도착해도 반영되고, 히스토리 재작성이 없다(#117 append-only 보존).
 */
internal fun greetingText(userName: String?): String =
    if (userName.isNullOrBlank()) {
        GREETING_TEXT
    } else {
        "안녕하세요. ${userName} 님!\nAI 어시스턴트 탱글이에요"
    }

/*
 * Fixed prompt copy [#120] — the scripted, non-AI bubbles: the mode intros, the Split write prompt,
 * the post-save "더 필요한 일" prompt, and the 저장 echo. Only the *result* bubbles ([ChatContract.State
 * .assistantText]) and result cards come from the AI; these framing prompts stay client-owned (per
 * #117 they carry no 👍/👎 — they are not AI answers).
 */
internal const val BD_INTRO = "오늘 해야하는 일을 모두 쏟아내주세요! 제가 정리해드릴게요!"
internal const val AD_INTRO = "해야 할 일을 한 문장으로 입력하면 제목과 예상 시간을 자동으로 정리해드릴게요 :)"
internal const val CV_INTRO = "지금 상황을 편하게 말해주세요. 새로 생긴 일이나 막히는 상황도 좋아요."
internal const val SP_WRITE_PROMPT = "쪼개고 싶은 일을 작성해주세요"
internal const val MORE_PROMPT = "더 필요한 일이 있으신가요?"
internal const val SAVE_LABEL = "저장하기"

/*
 * 신 BD 플로우 카피 (#131 — Figma "Brain dump" 413:11443 · "Break down" 413:11585). 일반 챗과
 * 온보딩이 공용으로 쓴다. BD 결과 버블은 서버 assistantText 대신 이 스크립트 고정 카피를 쓴다
 * (서버 응답은 reveal 트리거로만).
 */

/** BD 결과 버블 — 스크립트 고정 (서버 assistantText 미사용, #131). 개행은 카피의 일부다. */
internal const val BD_PICK_PROMPT = "오늘 할 일을 정리해봤어요.\n오늘 반드시 끝낼 3가지를 골라볼까요?"

/**
 * BD 확정 CTA + 저장 echo 라벨 (#131 — BD 전용, 개수 파라미터화). 디자인 정본은 선택 개수를
 * 라벨에 넣는다("3가지 저장하기"). [n]=0(=비활성 상태)이면 개수 없이 [SAVE_LABEL]로 폴백한다
 * ("0가지 저장하기"는 어색하고, 그 상태에선 어차피 누를 수 없다). echo 말풍선도 같은 라벨을
 * 쓴다(사용자 결정 — 누른 버튼과 말풍선 일치).
 */
internal fun startLabel(n: Int): String = if (n > 0) "${n}가지 저장하기" else SAVE_LABEL

/**
 * BD 카드 픽 상한 안내 캡션 (#131 — 카드 내 노출, 스낵바 금지). 상한이 세션마다 달라져(#148 — 오늘
 * 이미 배정된 만큼 자리가 준다) 고정 문구에서 함수로 바뀌었다.
 */
internal fun pickLimitNotice(limit: Int): String = "오늘 끝낼 일은 ${limit}개까지만 고를 수 있어요"

/** BD 저장 확인 버블 카피 (#131). */
internal fun bdSavedText(n: Int): String = "오늘 할 ${n}가지 일을 저장했어요."

/** BD 저장 후 쪼개기 질문 버블 (#131). */
internal const val SPLIT_PICK_PROMPT = "이 중에 더 작게 나눠보고 싶은 일이 있나요?"

/** Split-pick 카드 CTA (#131). */
internal const val SPLIT_PICK_CTA = "세분화하기"

/** Split-pick 스킵 텍스트 버튼 + 그 echo (#131 — 일반 챗 전용, 온보딩 미노출). */
internal const val SPLIT_SKIP_LABEL = "아직 없어"

/*
 * 재방문 진입 카피 (#148) — 인사 다음에 오늘 상황을 되짚어주는 안내 버블. 4모드 칩 picker를 대신해
 * "지금 뭘 하면 되는지"를 문장으로 알려준다. 개행(`\n`)은 카피의 일부다.
 */

/**
 * [ChatEntry.Refill] 안내 (#148) — [remaining]개를 더 고르자고 곧바로 권한다.
 *
 * 남은 할 일 **제목을 나열하지 않는다**(사용자 결정): 홈에서 방금 보고 온 목록을 챗이 다시 읊는 것이
 * 어색하고, 물어야 할 것은 "몇 개를 더 고를지"뿐이다. [allDone]일 때만 한 줄을 덧붙여 "정한 일을 다
 * 끝낸 상태"라는 맥락을 짚어준다(그 경우 [쪼개기] 칩도 없으므로 왜 선택지가 하나뿐인지가 설명된다).
 */
internal fun refillPrompt(remaining: Int, allDone: Boolean): String {
    val ask = "오늘 끝낼 일 ${remaining}개를 더 골라볼까요?"
    return if (allDone) "지금까지 정한 일은 모두 끝냈어요.\n$ask" else ask
}

/** [ChatEntry.SplitOnly] 안내 (#148) — 정원이 찼으니 담기 대신 하나를 골라 쪼개자고 권한다. */
internal const val SPLIT_ONLY_PROMPT =
    "오늘 할 일은 이미 다 정해졌어요.\n이 중에 더 작게 나눠보고 싶은 일이 있나요?"

/** [ChatEntry.AllDone] 안내 (#148) — 축하만 하고 대화를 열지 않는다. */
internal const val ALL_DONE_PROMPT =
    "오늘 할 일을 모두 끝냈어요!\n푹 쉬다가 내일 다시 만나요."

/**
 * 진입 분기가 히스토리에 얹는 안내 턴 (#148). 진입 직후와 저장/스킵 직후가 **같은 함수**를 쓰기
 * 때문에 "처음 열었을 때"와 "한 단계 끝냈을 때"의 안내가 갈라질 수 없다.
 *
 * [ChatEntry.FreshStart]는 빈 리스트다 — 인사 다음이 곧바로 BD 인트로여야 하는데 그 버블은
 * [activeSegment]의 기존 `bd_intro` 경로가 이미 그린다(모드가 BrainDump로 시드된다). 여기서 한 줄을
 * 더 붙이면 안내가 두 번 나온다. [ChatEntry.Standard]도 마찬가지로 비어 있다(정책 미개입).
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

/*
 * 진입 안내 버블의 id — 고정 프레이밍 문구라 턴 스코프가 아니다(피드백이 붙지 않는다, #117).
 */
internal const val ENTRY_REFILL_ID = "entry_refill"
internal const val ENTRY_SPLIT_ID = "entry_split"
internal const val ENTRY_ALL_DONE_ID = "entry_all_done"

/**
 * 온보딩 인사 버블 (#131 — 일반 인사와 달리 뒤에 질문·칩이 없다). 카피는 일반 인사와 **같고**
 * ([GREETING_TEXT] 시드 → 렌더 시 [greetingText]로 이름 치환, #131 후속) id만 달라 온보딩 히스토리
 * 시드([onboardingGreetingHistory])와 구분된다.
 */
internal const val ONB_GREETING_ID = "onb_greeting"
internal const val ONB_GREETING_TEXT = GREETING_TEXT

// TODO(#131): 디자인 확정 카피 대기 — 온보딩 완주 버블 문구는 임시본이다.
internal const val ONB_DONE_TEXT = "좋아요, 오늘의 준비는 끝났어요! 이제 홈에서 하나씩 시작해볼까요?"

/** 온보딩 완주 CTA 라벨 (#131). */
internal const val HOME_CTA_LABEL = "홈으로 가기"

/**
 * 렌더 시점에 [greetingText]로 카피가 치환되는 인사 버블 id들 — 일반 챗([GREETING_ID])과
 * **온보딩([ONB_GREETING_ID]) 둘 다**(#131 후속: 온보딩 인사에도 이름이 나와야 한다). 시드 텍스트는
 * 건드리지 않고 표시만 바꾸므로 히스토리/직렬화 형상은 불변이다.
 */
internal val GREETING_IDS: Set<String> = setOf(GREETING_ID, ONB_GREETING_ID)

/**
 * The copy a [ChatMessage.Ai] bubble renders with: 인사 버블([GREETING_IDS])이면 [userName] 개인화
 * 카피, 그 외에는 시드/AI 텍스트 그대로. 순수 함수라 `ChatMessageItem`(Composable) 없이 단위
 * 테스트할 수 있다.
 */
internal fun ChatMessage.Ai.displayText(userName: String?): String =
    if (id in GREETING_IDS) greetingText(userName) else text

/*
 * 결과 버블 id — 모드별 base + **턴 시퀀스**(#131 후속). 피드백(👍/👎)과 신고 대상이 이 id를 키로
 * 쓰므로([ChatContract.State.thumbsUpIds]·[ChatContract.State.reportTargetId]) 턴마다 달라야 한다:
 * 예전엔 모드별 고정 문자열이라 같은 세션의 새 턴(재입력·다시 정리하기·Split 이어가기)이 직전 턴의
 * 👍를 그대로 물려받아 활성으로 보였다.
 */

internal const val BD_RESULT_BASE = "bd_result"
internal const val AD_RESULT_BASE = "ad_result"
internal const val SP_TURN_BASE = "sp_turn"
internal const val CV_RESULT_BASE = "cv_result"

/**
 * 결과 AI 버블의 **턴 스코프 id** = `"<base>#<turnSeq>"`.
 *
 * - **결정적**: [activeSegment]는 매 렌더 재계산되는 순수 파생이라 난수·시각을 쓸 수 없다. 같은
 *   State면 항상 같은 id.
 * - **턴 중 불변**: [ChatContract.State.turnSeq]는 새 AI 턴이 시작될 때만 증가하므로(리듀서 규칙)
 *   카드 표시~저장 사이에는 id가 고정된다 = 👍 토글 상태가 유지된다.
 * - **턴 간 상이**: 새 턴이 시작되면 시퀀스가 올라 id가 반드시 달라진다.
 *
 * 결과 버블([ChatMessage.Ai])과 짝인 [ChatMessage.Feedback]이 **반드시 이 함수의 같은 호출 결과**를
 * 공유하도록 [activeSegment]가 지역 변수 하나로 묶어 쓴다(둘이 어긋날 수 없게).
 */
internal fun resultId(base: String, turnSeq: Int): String = "$base#$turnSeq"

/**
 * 결과 **카드** id — `"<prefix><index>#<turnSeq>"` (#131 후속). [resultId]를 그대로 재사용해 포맷이
 * 두 군데로 갈라지지 않게 한다.
 *
 * 카드 id는 [ChatContract.State.cardDrafts](연필 편집값)·[ChatContract.State.checkedCardIds](BD 체크)
 * ·[ChatContract.State.detailCardId](편집 시트)의 키다. 예전엔 `"sp0"`처럼 턴마다 재사용돼
 * [ChatContract.Event.SplitContinued]처럼 `copy`로 이어지는 경로에서 **직전 턴의 편집값이 새 턴의 같은
 * 인덱스 카드에 그대로 붙었다**(사용자가 편집한 적 없는 카드에 남의 값). 턴 스코프로 올려 그 매칭을
 * 원천 차단한다.
 */
internal fun cardId(prefix: String, index: Int, turnSeq: Int): String =
    resultId("$prefix$index", turnSeq)

/**
 * The transcript's leading turn: 인사 버블 한 줄뿐이다.
 *
 * **#148 — 4모드 칩 시드 제거**: 인사 뒤에 붙던 [ChatMessage.ModeChips]가 사라졌다. 무엇을 할지
 * 고르게 하는 대신 오늘 배정 개수로 대화를 자동 선택하므로([ChatEntry]), 이 시드 다음에 오는 것은
 * [entryTurns]가 얹는 상황별 안내다(판정이 도착하기 전 한 프레임은 인사만 보인다).
 */
internal fun greetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(GREETING_ID, GREETING_TEXT),
)

/**
 * 온보딩 첫 진입(NotStarted) 히스토리 시드 (#131): 인사 1버블뿐, 모드 칩 없음 — 이어지는 BD 인트로
 * 버블은 [activeSegment]의 기존 `bd_intro` 경로가 그린다(mode = BrainDump로 시드됨). 인사 id는
 * [ONB_GREETING_ID](모드 칩 없는 온보딩 시드를 일반 인사와 구분) — 이름 개인화 치환은 일반 인사와
 * **동일하게** 적용된다([GREETING_IDS], #131 후속).
 */
internal fun onboardingGreetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT),
)

/**
 * 온보딩 이어하기(TasksSaved) 히스토리 시드 (#131): 인사 → 저장 확인(bd_saved) → 쪼개기 모드 전환
 * 라벨 → 쪼개기 질문(bd_split_q). 유저 echo 없음(과거 세션의 입력은 재구성하지 않는다) —
 * [ChatMessage.SplitPick] 마커는 [activeSegment]가 라이브로 렌더한다.
 */
internal fun onboardingResumeHistory(saved: List<SavedTodo>): List<ChatMessage> = listOf(
    ChatMessage.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT),
    ChatMessage.Ai("bd_saved", bdSavedText(saved.size)),
    ChatMessage.ModeSwitch(ChatMode.Split.chipLabel()),
    ChatMessage.Ai("bd_split_q", SPLIT_PICK_PROMPT),
)

/**
 * Freeze the current mode segment into [ChatContract.State.history] (#9): keep only the
 * non-interactive turns ([ChatMessage.Ai]/[ChatMessage.User]/[ChatMessage.ModeSwitch]/
 * [ChatMessage.ModeChips]/[ChatMessage.EntryChips]) and drop the live markers
 * ([ChatMessage.Typing]/[ChatMessage.Confirmation]/[ChatMessage.WhatNowPick]/[ChatMessage.Feedback]/
 * [ChatMessage.SplitPick]/[ChatMessage.HomeCta], #131 — the inclusion filter drops the new markers
 * automatically) — this is what stops a frozen marker from re-expanding against a new state. Called
 * by [ChatViewModel.reduce] whenever a new segment starts (mode switch / 다시 작성하기 / 저장 후 새
 * 대화 / 진입 재판정 #148).
 *
 * 진입 칩([ChatMessage.EntryChips])이 보존 목록에 있는 이유는 [ChatMessage.ModeChips]와 같다 —
 * 정적 피커라 히스토리에 남아도 현재 상태를 다시 읽어 확장되지 않는다.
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
 * Pure reducer: builds the **current mode segment** of the transcript for [state] (#9). The
 * append-only scrollback lives in [ChatContract.State.history]; this function produces only the live
 * segment (with its markers) which [ChatContract.State.messages] appends to history. Deterministic
 * (same state → same list), so the derived list recomputes safely on every render.
 *
 * The framing prompts (intro / write prompt / saved / "더 필요한 일" / 모드 전환) are scripted; the
 * **result bubbles** ([ChatContract.State.assistantText]) and **result cards**
 * ([ChatContract.State.resultCards]) come from the real AI [#120]. On mode entry, a chip-tapped mode
 * ([ChatContract.State.chipEntered]) echoes the picked chip as a right-aligned user bubble + a
 * "✨ {label} 모드 전환" label before the mode's AI intro (Figma 189:13470); a context-entered Split
 * ([ChatContract.State.fromContext]) and a typed-into BrainDump skip that echo. After 저장
 * ([ChatContract.State.committed]) the flow shows the post-save turns + a re-pick
 * [ChatMessage.ModeChips] (#6). The 👍/👎 [ChatMessage.Feedback] marker is appended **only under a
 * mode's result card** (keyed to that result's AI id), so it shows on the substantive AI answer and
 * never on an intro / prompt / saved / "더 필요한 일" turn (#117).
 *
 * 모드 인트로(`bd_intro`/`ad_intro`/`cv_intro`)는 [ChatContract.State.introShown] 가드를 받는다
 * (#131 후속): 같은 세션에서 새 턴을 이어 붙이면 직전 세그먼트가 [freeze]로 히스토리에 실려 인트로가
 * 이미 위에 있으므로 다시 붙이지 않는다.
 */
internal fun activeSegment(state: ChatContract.State): List<ChatMessage> = buildList {
    // Mode-entry echo — only for a chip-tapped, non-context mode (§chipEntered).
    if (state.mode != ChatMode.None && state.chipEntered && !state.fromContext) {
        add(ChatMessage.User(state.mode.chipLabel()))
        add(ChatMessage.ModeSwitch(state.mode.chipLabel()))
    }
    when (state.mode) {
        ChatMode.None -> Unit // Idle: the greeting + chips live in history (greetingHistory()).

        ChatMode.BrainDump -> {
            // 온보딩 이어하기 판별 (#131): committed인데 이 세그먼트에서 dump가 오간 적이 없다
            // (userText·assistantText 둘 다 null) = TasksSaved 재구성 — committed 턴들(인사·
            // bd_saved·모드 전환·bd_split_q)은 이미 onboardingResumeHistory()로 history에 실려
            // 있으므로 라이브 세그먼트는 쪼개기 선택 카드만 그린다.
            val resumed = state.committed && state.userText == null && state.assistantText == null
            if (resumed) {
                add(ChatMessage.SplitPick)
            } else {
                // 인트로는 세션당 1번 (#131 후속): 같은 세션에서 새 턴을 이어 붙일 때
                // ([ChatContract.Event.TurnSubmitted] mid-flow)는 직전 세그먼트가 이미 얼려져
                // 히스토리에 인트로가 있으므로 introShown = true로 스킵한다.
                if (!state.introShown) add(ChatMessage.Ai("bd_intro", BD_INTRO))
                state.userText?.let { add(ChatMessage.User(it)) }
                if (state.thinking) add(ChatMessage.Typing)
                if (state.assistantText != null) {
                    // 결과 버블 ↔ Feedback 마커가 같은 턴 스코프 id를 공유한다 (#131 후속).
                    val bdResultId = resultId(BD_RESULT_BASE, state.turnSeq)
                    if (state.resultCards.isNotEmpty()) {
                        // BD 결과 버블은 스크립트 고정 (#131) — 서버 assistantText는 reveal 트리거로만.
                        add(ChatMessage.Ai(bdResultId, BD_PICK_PROMPT))
                        add(ChatMessage.Confirmation)
                        // Feedback attaches to the result answer only (#117), never the intro/saved turns.
                        add(ChatMessage.Feedback(bdResultId))
                    } else {
                        // 카드 0개 = AI가 실행할 일을 못 뽑은 턴 — 픽 카피("…골라볼까요?")를 쓰면
                        // 카드 없는 모순 화면이 되므로 서버의 재입력 안내를 그대로 노출한다.
                        // resultVisible=false로 남아 입력바 재전송이 새 dump를 시작한다.
                        add(ChatMessage.Ai(bdResultId, state.assistantText))
                    }
                }
                if (state.committed) {
                    // 저장 후 쪼개기 질문 단계 (#131): echo → 저장 확인 → 쪼개기 모드 전환 라벨 →
                    // 쪼개기 질문 → 선택 카드. "더 필요한 일" 프롬프트·ModeChips는 이 분기에 없다 —
                    // 스킵([아직 없어], 일반 챗)이 SplitSkipped로 그 턴을 만든다.
                    add(ChatMessage.User(startLabel(state.savedCount)))
                    add(ChatMessage.Ai("bd_saved", bdSavedText(state.savedCount)))
                    add(ChatMessage.ModeSwitch(ChatMode.Split.chipLabel()))
                    add(ChatMessage.Ai("bd_split_q", SPLIT_PICK_PROMPT))
                    add(ChatMessage.SplitPick)
                }
            }
        }

        ChatMode.QuickAdd -> {
            // 인트로는 세션당 1번 (#131 후속 — BrainDump 분기 주석 참조).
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
                // 진입점 은퇴 (#148): QuickAdd로 들어올 수 있는 표면이 없어져 이 분기는 도달
                // 불가다(모드 코드는 유지 — 삭제하지 않는다). 그래서 옛 4모드 칩 마무리도 그대로 둔다.
                add(ChatMessage.Ai("ad_more", MORE_PROMPT))
                add(ChatMessage.ModeChips)
            }
        }

        ChatMode.Split -> {
            if (state.splitTarget == null && state.pickTargets.isNotEmpty()) {
                // 쪼갤 대상을 **고르는** 단계 (#148): 오늘 이미 정해진 할 일이 후보로 있으면
                // write-first 대신 선택 카드를 띄운다(같은 일을 다시 적게 하지 않는다).
                // 칩으로 들어왔을 때만 질문 버블을 얹는다 — 진입 판정([ChatEntry.SplitOnly])으로
                // 열린 경우엔 그 안내가 이미 히스토리에 있어([entryTurns]) 두 번 묻는 꼴이 된다.
                if (state.chipEntered) add(ChatMessage.Ai("sp_pick_prompt", SPLIT_PICK_PROMPT))
                add(ChatMessage.SplitPick)
            } else if (state.splitTarget == null) {
                // Write-first (#117): prompt the user to type the task to split (no existing-todo picker).
                add(ChatMessage.Ai("sp_write_prompt", SP_WRITE_PROMPT))
            } else {
                // The typed-target echo (chip entry) and each answered question are frozen into
                // history by the reducer, so the live segment is just the current AI turn: a
                // question turn (assistantText + option chips) or a decompose turn (steps + 저장).
                if (state.thinking) {
                    add(ChatMessage.Typing)
                } else {
                    val spTurnId = resultId(SP_TURN_BASE, state.turnSeq)
                    state.assistantText?.let { add(ChatMessage.Ai(spTurnId, it)) }
                    if (state.splitOptions.isNotEmpty()) add(ChatMessage.SplitOptions)
                    if (state.resultVisible && state.resultCards.isNotEmpty()) {
                        add(ChatMessage.Confirmation)
                        add(ChatMessage.Feedback(spTurnId))
                    }
                }
                if (state.committed) {
                    add(ChatMessage.User(SAVE_LABEL))
                    add(ChatMessage.Ai("sp_saved", "'${state.splitTarget}' 할 일에 ${state.savedCount}가지의 하위 항목을 추가했어요."))
                    if (state.onboarding) {
                        // 온보딩 완주 (#131): 홈 CTA로 종결 — "더 필요한 일"·모드 칩 미노출.
                        add(ChatMessage.Ai("onb_done", ONB_DONE_TEXT))
                        add(ChatMessage.HomeCta)
                    }
                    // 일반 챗은 여기서 끝맺지 않는다 (#148): 저장 직후 개수를 다시 판정해
                    // ([ChatContract.Event.EntryResolved]) 다음 단계를 안내하므로, 예전의
                    // "더 필요한 일이 있으신가요?" + 4모드 칩은 제거됐다(진입점 은퇴).
                }
            }
        }

        ChatMode.WhatNow -> {
            // 인트로는 세션당 1번 (#131 후속 — BrainDump 분기 주석 참조).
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
                // 진입점 은퇴 (#148) — QuickAdd 분기와 같은 이유로 도달 불가(모드 코드는 유지).
                add(ChatMessage.Ai("cv_more", MORE_PROMPT))
                add(ChatMessage.ModeChips)
            }
        }
    }
}

/**
 * Serializes the transcript into the human-readable text sent with a report [#91] — one line per
 * text turn (`"AI: …"` / `"사용자: …"`), the reported AI line prefixed with `"[신고 대상] "`.
 * Non-text markers (typing indicator, cards, "모드 전환" label, mode chips, feedback) are omitted.
 * Pure — the ViewModel calls it at submit time with the current [messages] and [targetId].
 */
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
            ChatMessage.SplitOptions,
            ChatMessage.SplitPick,
            ChatMessage.HomeCta,
            -> null
            is ChatMessage.EntryChips -> null
            is ChatMessage.ModeSwitch -> null
            is ChatMessage.Feedback -> null
        }
    }.joinToString("\n")
