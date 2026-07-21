package com.untangle.feature.chat.presentation

import com.untangle.core.common.model.Importance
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
 * carry no data — the screen expands them by reading the current [ChatContract.State]. The greeting +
 * mode chips are the transcript's leading turn ([greetingHistory]). Feature-local, `internal`.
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
     * Carries a **deterministic** [id] (mode + step, e.g. `"bd_result"`) so the result card's [Feedback]
     * marker keys off a stable value even though the transcript is a derived list ([activeSegment])
     * recomputed on every render — the thumbs-up set + report target key off this [id].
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

    /** The four mode chips (greeting picker + post-save "더 필요한 일" re-picker, #6). Frozen into history. */
    @Serializable
    data object ModeChips : ChatMessage

    /**
     * Split **question-turn** reply chips [#120] — the AI asked a clarifying question, so this marker
     * renders [ChatContract.State.splitOptions] as tappable chips (a picked chip continues the
     * decompose). Only on a question turn (items==null); never frozen into history.
     */
    @Serializable
    data object SplitOptions : ChatMessage

    /**
     * 👍/👎 feedback marker (#4) — appended once **directly under a mode's result card** (keyed to
     * that result's AI [id], e.g. `"bd_result"`), so feedback shows on the substantive AI answer only,
     * not on intros / prompts / saved / "더 필요한 일" turns (#117). Never frozen into history (only the
     * live segment shows it).
     */
    @Serializable
    data class Feedback(val id: String) : ChatMessage
}

/**
 * One AI-suggested task card in the confirmation card [#120]. The AI service fills [title], [memo],
 * [importance] and [estimateMinutes] (mapped from the server `TaskDraft` — date/time attributes are
 * not surfaced yet, #95). For [ChatMode.Split] the [order] carries the 1-based step number (배열 순서 =
 * 실행 순서). The [id] is a stable per-turn key (`"<mode><index>"`) so the [ChatMessage.Feedback] set +
 * per-card drafts key off it. Feature-local, `internal`.
 */
internal data class SuggestionCard(
    val id: String,
    val title: String,
    val memo: String?,
    val importance: Importance,
    val estimateMinutes: Int?,
    val order: Int? = null,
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

/** #3 single-line greeting copy (replaces the old 3-line intro). */
internal const val GREETING_TEXT =
    "안녕하세요! AI 어시스턴트 탱글이에요. 어떤 도움이 필요하신가요?"

/**
 * 인사 버블 카피 (#129 이름 개인화) — 저장된 이름이 있으면 "안녕하세요! {이름}님! …", 없으면
 * [GREETING_TEXT] 그대로. **렌더 시점 치환**이다: 히스토리에는 여전히 [GREETING_ID] +
 * [GREETING_TEXT]가 시드되고([greetingHistory] 불변 — 구조/seed 방식 유지), `ChatMessageItem`이
 * [GREETING_ID] 버블만 이 함수로 카피를 바꿔 그린다 — 이름이 인사 시드 이후(비동기 DataStore
 * 로드)에 도착해도 반영되고, 히스토리 재작성이 없다(#117 append-only 보존).
 */
internal fun greetingText(userName: String?): String =
    if (userName.isNullOrBlank()) {
        GREETING_TEXT
    } else {
        "안녕하세요! ${userName}님! AI 어시스턴트 탱글이에요. 어떤 도움이 필요하신가요?"
    }

/*
 * Fixed prompt copy [#120] — the scripted, non-AI bubbles: the mode intros, the Split write prompt,
 * the post-save "더 필요한 일" prompt, and the 저장 echo. Only the *result* bubbles ([ChatContract.State
 * .assistantText]) and result cards come from the AI; these framing prompts stay client-owned (per
 * #117 they carry no 👍/👎 — they are not AI answers).
 */
internal const val BD_INTRO = "머릿속에 떠오르는 것들을 그대로 말해주세요. 실행하기 쉬운 할 일로 정리해드릴게요."
internal const val AD_INTRO = "해야 할 일을 한 문장으로 입력하면 제목과 예상 시간을 자동으로 정리해드릴게요 :)"
internal const val CV_INTRO = "지금 상황을 편하게 말해주세요. 새로 생긴 일이나 막히는 상황도 좋아요."
internal const val SP_WRITE_PROMPT = "쪼개고 싶은 일을 작성해주세요"
internal const val MORE_PROMPT = "더 필요한 일이 있으신가요?"
internal const val SAVE_LABEL = "저장하기"

/** The transcript's leading turn: the greeting bubble + the four mode chips (the idle picker, #9). */
internal fun greetingHistory(): List<ChatMessage> = listOf(
    ChatMessage.Ai(GREETING_ID, GREETING_TEXT),
    ChatMessage.ModeChips,
)

/**
 * Freeze the current mode segment into [ChatContract.State.history] (#9): keep only the
 * non-interactive turns ([ChatMessage.Ai]/[ChatMessage.User]/[ChatMessage.ModeSwitch]/
 * [ChatMessage.ModeChips]) and drop the live markers ([ChatMessage.Typing]/[ChatMessage.Confirmation]
 * / [ChatMessage.WhatNowPick]/[ChatMessage.Feedback]) — this is what stops
 * a frozen marker from re-expanding against a new state. Called by [ChatViewModel.reduce] whenever a
 * new segment starts (mode switch / 다시 작성하기 / 저장 후 새 대화).
 */
internal fun ChatContract.State.freeze(): List<ChatMessage> =
    history + activeSegment(this).filter {
        it is ChatMessage.Ai || it is ChatMessage.User ||
            it is ChatMessage.ModeSwitch || it is ChatMessage.ModeChips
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
            add(ChatMessage.Ai("bd_intro", BD_INTRO))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) add(ChatMessage.Typing)
            state.assistantText?.let { text ->
                add(ChatMessage.Ai("bd_result", text))
                if (state.resultCards.isNotEmpty()) {
                    add(ChatMessage.Confirmation)
                    // Feedback attaches to the result answer only (#117), never the intro/saved/more turns.
                    add(ChatMessage.Feedback("bd_result"))
                }
            }
            if (state.committed) {
                add(ChatMessage.User(SAVE_LABEL))
                add(ChatMessage.Ai("bd_saved", "${state.savedCount}개 항목을 할 일 목록으로 저장했어요."))
                add(ChatMessage.Ai("bd_more", MORE_PROMPT))
                add(ChatMessage.ModeChips)
            }
        }

        ChatMode.QuickAdd -> {
            add(ChatMessage.Ai("ad_intro", AD_INTRO))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) add(ChatMessage.Typing)
            state.assistantText?.let { text ->
                add(ChatMessage.Ai("ad_result", text))
                if (state.resultCards.isNotEmpty()) {
                    add(ChatMessage.Confirmation)
                    add(ChatMessage.Feedback("ad_result"))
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
            if (state.splitTarget == null) {
                // Write-first (#117): prompt the user to type the task to split (no existing-todo picker).
                add(ChatMessage.Ai("sp_write_prompt", SP_WRITE_PROMPT))
            } else {
                // The typed-target echo (chip entry) and each answered question are frozen into
                // history by the reducer, so the live segment is just the current AI turn: a
                // question turn (assistantText + option chips) or a decompose turn (steps + 저장).
                if (state.thinking) {
                    add(ChatMessage.Typing)
                } else {
                    state.assistantText?.let { add(ChatMessage.Ai("sp_turn", it)) }
                    if (state.splitOptions.isNotEmpty()) add(ChatMessage.SplitOptions)
                    if (state.resultVisible && state.resultCards.isNotEmpty()) {
                        add(ChatMessage.Confirmation)
                        add(ChatMessage.Feedback("sp_turn"))
                    }
                }
                if (state.committed) {
                    add(ChatMessage.User(SAVE_LABEL))
                    add(ChatMessage.Ai("sp_saved", "'${state.splitTarget}' 할 일에 ${state.savedCount}가지의 하위 항목을 추가했어요."))
                    add(ChatMessage.Ai("sp_more", MORE_PROMPT))
                    add(ChatMessage.ModeChips)
                }
            }
        }

        ChatMode.WhatNow -> {
            add(ChatMessage.Ai("cv_intro", CV_INTRO))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) add(ChatMessage.Typing)
            if (state.whatNowRec != null) {
                state.assistantText?.let { add(ChatMessage.Ai("cv_result", it)) }
                add(ChatMessage.WhatNowPick)
                add(ChatMessage.Feedback("cv_result"))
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
            -> null
            is ChatMessage.ModeSwitch -> null
            is ChatMessage.Feedback -> null
        }
    }.joinToString("\n")
