package com.untangle.feature.chat.presentation

/**
 * The four AI co-planning **modes** the Chat overlay offers (product spec v1 §4~7 · Figma 정본 [Chat]
 * flows) plus the idle [None] state. Each mode runs a fixed scripted flow — there is no real AI and
 * the AI transcript is a mock script; only 저장/담기 persists real todos (#84). Feature-local,
 * `internal`.
 *
 * - [QuickAdd] 할 일 추가 (§6, Figma 127:7487): one sentence → single task card (제목·예상시간·메모) → 저장.
 * - [BrainDump] 할 일 쏟아내기 (§4, Figma 118:1446~127:6124): free dump → candidate cards → 저장.
 * - [WhatNow] 지금 한 개 정하기 (§7): situation → one "now" pick + reason → 수락 / 다른 제안.
 * - [Split] 쪼개기 (§5, Figma 196:20213~196:22744): target picker → schedule question → ordered step
 *   cards (드래그 핸들 + ⋯ 수정/삭제) → 저장.
 */
internal enum class ChatMode { None, BrainDump, Split, QuickAdd, WhatNow }

/**
 * One item in the chat transcript. The list is **derived** from [ChatContract.State] (see
 * [chatScript]); the screen renders each item with a matching composable. The rich markers
 * ([Confirmation]/[SplitPicker]/[WhatNowPick]/[Typing]) carry no data — the screen expands them by
 * reading the current [ChatContract.State] (mode, checked/deleted sets, candidates). The greeting +
 * mode chips are the transcript's leading turn (`GreetingTurn`, #100). Feature-local, `internal`.
 */
internal sealed interface ChatMessage {

    /**
     * AI co-planner bubble (left-aligned, white speech bubble with a sharp top-start corner, #100).
     * Carries a **deterministic** [id] (mode + step, e.g. `"bd_result"`) so the 👍/👎 feedback
     * actions [#91] have a stable key even though the transcript is a derived list [chatScript]
     * recomputed on every render — the thumbs-up toggle set and the report target key off this [id]
     * (never an index or random value).
     */
    data class Ai(val id: String, val text: String) : ChatMessage

    /** User bubble (right-aligned, `primary.normal` violet with a sharp bottom-end corner). */
    data class User(val text: String) : ChatMessage

    /** Animated "…" typing indicator bubble (Figma chat typing dots). */
    data object Typing : ChatMessage

    /** The result confirmation card: QuickAdd fields / BrainDump rows / Split steps + CTA (§0.4). */
    data object Confirmation : ChatMessage

    /** The Split target picker card: active-todo rows (check + title + badge + time) + [이 할 일 쪼개기] (§5 (a)). */
    data object SplitPicker : ChatMessage

    /** WhatNow "지금 할 일" pick card + reason + 수락 / 다른 제안 (§7). */
    data object WhatNowPick : ChatMessage

    /** "✨ {label} 모드 전환" label shown right after a mode chip is picked (Figma 189:13470). */
    data class ModeSwitch(val label: String) : ChatMessage
}

/**
 * One AI-suggested task card in the confirmation card (§0.5 — AI fills **title + estimated
 * minutes only**, no date/time attributes). For [ChatMode.Split] the [order] carries the
 * 1-based step number (배열 순서 = 실행 순서). Feature-local, `internal`.
 */
internal data class SuggestionCard(
    val id: String,
    val title: String,
    val estimateMinutes: Int?,
    val order: Int? = null,
)

/**
 * The user's per-card edits in the confirmation card (§0.4 수정). The corner 연필 / ⋯ 수정하기 opens an
 * edit sheet that edits title (+ memo + importance + estimate for QuickAdd/BrainDump; title only for
 * Split steps), and 저장 persists these values ([ChatViewModel] → `CommittedTask`). A card with no
 * draft falls back to the scripted card (see [ChatContract.State.effectiveDraft]). Feature-local.
 */
internal data class CardDraft(
    val title: String,
    val memo: String,
    val importance: com.untangle.feature.chat.domain.model.Importance,
    val minutes: Int?,
)

/** The single "지금 할 일" recommendation for the WhatNow flow (§7 — pick + reason + first step). */
internal data class WhatNowRecommendation(
    val taskTitle: String,
    val reason: String,
    val firstStep: String?,
)

/**
 * The chip label for each mode — the single source of truth shared by the greeting chips
 * ([com.untangle.feature.chat.presentation.component.GreetingTurn]) and the mode-entry echo bubble +
 * "✨ 모드 전환" label in [chatScript], so the two can never drift (Figma 189:13470).
 */
internal fun ChatMode.chipLabel(): String = when (this) {
    ChatMode.None -> ""
    ChatMode.QuickAdd -> "할 일 추가"
    ChatMode.BrainDump -> "할 일 쏟아내기"
    ChatMode.WhatNow -> "지금 한 개 정하기"
    ChatMode.Split -> "쪼개기"
}

/**
 * The mock suggestion cards for a result-bearing mode (§4·§5·§6, Figma 정본 카피). Deterministic and
 * pure: BrainDump → 5 candidates, Split → 5 ordered steps, QuickAdd → 1 card echoing the user's
 * sentence. Estimated minutes are mock. No date/time attributes (spec §0.3 — 날짜·시간 없음).
 */
internal fun suggestionCards(mode: ChatMode, userText: String?): List<SuggestionCard> = when (mode) {
    // Figma 127:6124 result cards.
    ChatMode.BrainDump -> listOf(
        SuggestionCard("bd1", "회의 자료 준비", estimateMinutes = 60),
        SuggestionCard("bd2", "엄마에게 전화하기", estimateMinutes = 5),
        SuggestionCard("bd3", "약국에서 약 받기", estimateMinutes = 20),
        SuggestionCard("bd4", "가볍게 운동하기", estimateMinutes = 30),
        SuggestionCard("bd5", "세금 신고 확인", estimateMinutes = 50),
    )

    // Figma 196:22139 step list (드래그 핸들 · ⋯ 수정/삭제 · 시간 없음).
    ChatMode.Split -> listOf(
        SuggestionCard("sp1", "발표 가이드라인 확인", estimateMinutes = null, order = 1),
        SuggestionCard("sp2", "작업물 파일 찾기", estimateMinutes = null, order = 2),
        SuggestionCard("sp3", "레퍼런스 3개 찾기", estimateMinutes = null, order = 3),
        SuggestionCard("sp4", "자료 디자인 다듬기", estimateMinutes = null, order = 4),
        SuggestionCard("sp5", "PDF 용량 압축하기", estimateMinutes = null, order = 5),
    )

    // Figma 127:7487 — the single card echoes the user's sentence as a task title (예상 시간 mock).
    ChatMode.QuickAdd -> listOf(
        SuggestionCard("ad1", userText?.trim().orEmpty().ifEmpty { "새 할 일" }, estimateMinutes = 20),
    )

    else -> emptyList()
}

/**
 * The WhatNow pick (§7). Before [rejectedFirst] the primary recommendation; after one
 * "다른 제안" the alternate (the first pick is excluded — §7 직전 제외 재제안 1회). Pure/mock.
 */
internal fun whatNowRecommendation(rejectedFirst: Boolean): WhatNowRecommendation =
    if (!rejectedFirst) {
        WhatNowRecommendation(
            taskTitle = "발표 자료 준비",
            reason = "마감이 가장 가깝고, 5분이면 첫 단추를 끼울 수 있어요.",
            firstStep = "발표 목차 3줄만 적어보기",
        )
    } else {
        WhatNowRecommendation(
            taskTitle = "이력서 업데이트",
            reason = "짧게 끝낼 수 있어 지금 부담이 가장 적어요.",
            firstStep = "가장 최근 경력 한 줄 추가하기",
        )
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
 * Pure reducer: builds the scripted transcript for the current [state]. Deterministic
 * (same state → same list), so the derived `ChatContract.State.messages` recomputes safely
 * on every render. All copy is mock and demonstrates the product flow shapes (§4~7, Figma 정본).
 *
 * On mode entry the picked chip is echoed as a right-aligned user bubble + a "✨ {label} 모드 전환"
 * label before the mode's AI intro (Figma 189:13470) — but a **context-entered Split** (from a
 * todo's 쪼개기 button, [ChatContract.State.fromContext]) skips that echo since no chip was tapped.
 * The result markers ([ChatMessage.Confirmation]/[ChatMessage.SplitPicker]/[ChatMessage.WhatNowPick])
 * are expanded by the screen from [state]. After 저장 ([ChatContract.State.committed]) the flow
 * continues in-conversation (echo + "저장했어요" + "더 필요한 일이 있으신가요?", Figma 127:6124/196:22744).
 */
internal fun chatScript(state: ChatContract.State): List<ChatMessage> = buildList {
    // Mode-entry echo — skipped for a context-entered Split (no chip was tapped).
    if (state.mode != ChatMode.None && !state.fromContext) {
        add(ChatMessage.User(state.mode.chipLabel()))
        add(ChatMessage.ModeSwitch(state.mode.chipLabel()))
    }
    when (state.mode) {
        ChatMode.None -> Unit // Idle: the greeting + chips are the leading GreetingTurn (#100).

        ChatMode.BrainDump -> {
            add(ChatMessage.Ai("bd_intro", "머릿속에 떠오르는 것들을 그대로 말해주세요. 실행하기 쉬운 할 일로 정리해드릴게요."))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) add(ChatMessage.Typing)
            if (state.resultVisible) {
                add(ChatMessage.Ai("bd_result", "해야 할 일을 이렇게 정리해 봤어요. 확인하고 담아주시면 할 일로 저장할게요."))
                add(ChatMessage.Confirmation)
            }
            if (state.committed) {
                add(ChatMessage.User("이대로 저장하기"))
                add(ChatMessage.Ai("bd_saved", "${state.savedCount}개 항목을 할 일 목록으로 저장했어요."))
                add(ChatMessage.Ai("bd_more", "더 필요한 일이 있으신가요?"))
            }
        }

        ChatMode.QuickAdd -> {
            add(ChatMessage.Ai("ad_intro", "해야 할 일을 한 문장으로 입력하면 제목과 예상 시간을 자동으로 정리해드릴게요 :)"))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) add(ChatMessage.Typing)
            if (state.resultVisible) {
                add(ChatMessage.Ai("ad_result", "말씀하신 내용을 바탕으로 할 일을 정리했어요. 확인해주시면 할 일 목록에 저장할게요."))
                add(ChatMessage.Confirmation)
            }
            if (state.committed) {
                add(ChatMessage.User("이대로 저장하기"))
                add(ChatMessage.Ai("ad_saved", "‘${state.savedTitle.orEmpty()}’를 할 일 목록으로 저장했어요."))
                add(ChatMessage.Ai("ad_more", "더 필요한 일이 있으신가요?"))
            }
        }

        ChatMode.Split -> {
            if (state.splitTarget == null) {
                // (a) Target picker card (§5 (a)).
                add(ChatMessage.Ai("sp_target_prompt", "기존 할 일 중, 쪼개고 싶은 것이 무엇인가요?"))
                add(ChatMessage.SplitPicker)
            } else {
                if (!state.fromContext) add(ChatMessage.User("이 할 일 쪼개기"))
                if (!state.questionResolved) {
                    // (b) Schedule question — answered by free text via the input bar (§5 정본).
                    add(
                        ChatMessage.Ai(
                            "sp_question",
                            "‘${state.splitTarget}’을 더 쉽게 시작할 수 있도록 작은 단계로 쪼개볼게요. " +
                                "할 일을 마무리해야 하는 일정이 어떻게 되나요?",
                        ),
                    )
                } else {
                    state.splitAnswer?.let { add(ChatMessage.User(it)) }
                    if (state.thinking) add(ChatMessage.Typing)
                    if (state.resultVisible) {
                        add(ChatMessage.Ai("sp_result", "일정에 맞춰 아래와 같은 단계로 나눠봤어요. 확인하고 수정하시면 하위 항목으로 저장할게요."))
                        add(ChatMessage.Confirmation)
                    }
                    if (state.committed) {
                        add(ChatMessage.User("이대로 저장하기"))
                        add(ChatMessage.Ai("sp_saved", "‘${state.splitTarget}’ 할 일에 ${state.savedCount}가지의 하위 항목을 추가했어요."))
                        add(ChatMessage.Ai("sp_more", "더 필요한 일이 있으신가요?"))
                    }
                }
            }
        }

        ChatMode.WhatNow -> {
            add(ChatMessage.Ai("cv_intro", "지금 상황을 편하게 말해주세요. 새로 생긴 일이나 막히는 상황도 좋아요."))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) add(ChatMessage.Typing)
            if (state.resultVisible) {
                add(ChatMessage.Ai("cv_result", "지금은 이거 하나면 충분해요."))
                add(ChatMessage.WhatNowPick)
            }
        }
    }
}

/**
 * Serializes the transcript into the human-readable text sent with a report [#91] — one line per
 * text turn (`"AI: …"` / `"사용자: …"`), the reported AI line prefixed with `"[신고 대상] "`.
 * Non-text markers (typing indicator, confirmation / Split picker / WhatNow cards, "모드 전환" label)
 * are omitted. Pure — the ViewModel calls it at submit time with the current [messages] and [targetId].
 */
internal fun serializeTranscript(messages: List<ChatMessage>, targetId: String?): String =
    messages.mapNotNull { message ->
        when (message) {
            is ChatMessage.Ai ->
                (if (message.id == targetId) "[신고 대상] " else "") + "AI: ${message.text}"
            is ChatMessage.User -> "사용자: ${message.text}"
            ChatMessage.Typing,
            ChatMessage.Confirmation,
            ChatMessage.SplitPicker,
            ChatMessage.WhatNowPick,
            -> null
            is ChatMessage.ModeSwitch -> null
        }
    }.joinToString("\n")
