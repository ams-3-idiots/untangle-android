package com.untangle.feature.chat.presentation

import com.untangle.feature.chat.domain.model.Importance

/**
 * The four AI co-planning **modes** the Chat overlay offers (product spec v1 §4~7) plus the
 * idle [None] state (empty script — the greeting + mode chips are the transcript's leading AI
 * turn `GreetingTurn`, always visible, #100). Each mode runs a fixed scripted flow — there is no
 * real AI and no data layer; the content is a mock script that demonstrates the *shape* of
 * each product flow (BD/SP/AD/CV). Feature-local, `internal`.
 *
 * - [BrainDump] 생각 쏟아내기 (§4): free dump → candidate cards → 담기.
 * - [Split] 쪼개기 (§5): target task → skippable clarify question → ordered step cards → 담기.
 * - [QuickAdd] 빠른 추가 (§6): one sentence → single task card (+clarify) → 담기.
 * - [WhatNow] 지금 뭐하지 (§7): situation → one "now" pick + reason → 수락 / 다른 제안.
 */
internal enum class ChatMode { None, BrainDump, Split, QuickAdd, WhatNow }

/**
 * One item in the chat transcript. The list is **derived** from [ChatContract.State] (see
 * [chatScript]); the screen renders each item with a matching composable. The rich markers
 * ([Confirmation]/[WhatNowPick]/[Typing]/[ProcessingBadge]) carry no data — the screen
 * expands them by reading the current [ChatContract.State] (checked/excluded sets, mode).
 * The greeting + mode chips are the transcript's leading turn (`GreetingTurn`, #100); the Split
 * target/answer rows are **not** transcript items — they render as a state-derived panel pinned
 * above the input bar (see `ChatScreen`). Feature-local, `internal`.
 */
internal sealed interface ChatMessage {

    /** AI co-planner bubble (left-aligned, `background.darkgray` grey). */
    data class Ai(val text: String) : ChatMessage

    /** User bubble (right-aligned, `primary.lighter` lavender). */
    data class User(val text: String) : ChatMessage

    /** Animated "…" typing indicator bubble (design wireframe chat2). */
    data object Typing : ChatMessage

    /** "✨ 처리 완료" status badge above the result summary (design wireframe chat3). */
    data object ProcessingBadge : ChatMessage

    /** The common confirmation UI: suggestion cards + per-card check/수정 (§0.4 확정 UI). */
    data object Confirmation : ChatMessage

    /** WhatNow "지금 할 일" pick card + reason + 수락 / 다른 제안 (§7). */
    data object WhatNowPick : ChatMessage

    /** "✨ {label} 모드 전환" label shown right after a mode chip is picked (Figma 189:13470). */
    data class ModeSwitch(val label: String) : ChatMessage
}

/**
 * One AI-suggested task card in the confirmation UI (§0.5 — AI fills **title + estimated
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
 * The user's per-card edits in the confirmation UI (§0.4 수정) [#84 연장]. Replaces the old
 * title-only `editedTitles` map: the corner 연필 now opens a full detail sheet
 * ([com.untangle.feature.chat.presentation.component.ChatCardDetailSheet]) that edits title + memo +
 * importance + estimate, and 담기 persists these values ([ChatViewModel] → `CommittedTask`). A card
 * with no draft falls back to the scripted card (see [ChatContract.State.effectiveDraft]).
 * Feature-local, `internal`.
 */
internal data class CardDraft(
    val title: String,
    val memo: String,
    val importance: Importance,
    val minutes: Int?,
)

/** The single "지금 할 일" recommendation for the WhatNow flow (§7 — pick + reason + first step). */
internal data class WhatNowRecommendation(
    val taskTitle: String,
    val reason: String,
    val firstStep: String?,
)

/** Split clarify-question answer rows above the input bar (§5 구체화 질문 — 각 질문 건너뛰기 가능). */
internal val SPLIT_ANSWERS: List<String> = listOf("어디서 시작할지 모르겠어요", "시간이 부족해요", "완벽하게 하려다 멈춰요")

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
 * The mock suggestion cards for a result-bearing mode (§4·§5·§6). Deterministic and pure:
 * BrainDump → 3 candidates, Split → 4 ordered steps, QuickAdd → 1 card echoing the user's
 * sentence. Estimated minutes are mock. No date/time attributes (spec §0.3 — 날짜·시간 없음).
 */
internal fun suggestionCards(mode: ChatMode, userText: String?): List<SuggestionCard> = when (mode) {
    ChatMode.BrainDump -> listOf(
        SuggestionCard("bd1", "이번 주 세일 상품 확인하기", estimateMinutes = 10),
        SuggestionCard("bd2", "팀 회의 자료 정리하기", estimateMinutes = 30),
        SuggestionCard("bd3", "추천받은 유튜브 영상 보기", estimateMinutes = 20),
    )

    ChatMode.Split -> listOf(
        SuggestionCard("sp1", "전체 그림 그리기 — 목차·범위 정하기", estimateMinutes = 15, order = 1),
        SuggestionCard("sp2", "핵심 부분 먼저 만들기", estimateMinutes = 40, order = 2),
        SuggestionCard("sp3", "초안 완성하고 빈 곳 채우기", estimateMinutes = 30, order = 3),
        SuggestionCard("sp4", "가볍게 한 번 점검·리허설하기", estimateMinutes = 20, order = 4),
    )

    ChatMode.QuickAdd -> listOf(
        SuggestionCard("ad1", userText?.trim().orEmpty().ifEmpty { "새 할 일" }, estimateMinutes = 30),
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

/** "예상 N분" / "예상 N시간 M분" label for a card (§0.5 예상 소요 시간). Null when unknown. */
internal fun estimateLabel(minutes: Int?): String? {
    if (minutes == null) return null
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "예상 ${h}시간 ${m}분"
        h > 0 -> "예상 ${h}시간"
        else -> "예상 ${m}분"
    }
}

/**
 * Pure reducer: builds the scripted transcript for the current [state]. Deterministic
 * (same state → same list), so the derived `ChatContract.State.messages` recomputes safely
 * on every render. All copy is mock and demonstrates the product flow shapes (§4~7).
 *
 * The interactive result markers ([ChatMessage.Confirmation] etc.) are appended once the
 * flow reaches its result; the screen renders them by reading [state] (checked/excluded
 * sets, mode) so the transcript model stays free of transient UI selection state.
 * The greeting + mode chips are the transcript's leading turn (`GreetingTurn`, rendered by
 * `ChatScreen`, not part of this script), and the Split target/answer rows render as a panel
 * pinned above the input bar — so [ChatMode.None] yields an empty script list here (§0.2).
 */
internal fun chatScript(state: ChatContract.State): List<ChatMessage> = buildList {
    // On mode entry, echo the picked chip as a right-aligned user bubble + a "✨ {label} 모드 전환"
    // label before the mode's AI intro — the dev-mockup pattern applied uniformly to all four
    // modes (Figma 189:13470), so every chip yields the same conversational shape (#100).
    if (state.mode != ChatMode.None) {
        add(ChatMessage.User(state.mode.chipLabel()))
        add(ChatMessage.ModeSwitch(state.mode.chipLabel()))
    }
    when (state.mode) {
        // Idle: empty script — the greeting + mode chips are the transcript's leading turn
        // (`GreetingTurn`, rendered by ChatScreen), so nothing is added here (#100).
        ChatMode.None -> Unit

        ChatMode.BrainDump -> {
            add(ChatMessage.Ai("머릿속에 있는 생각을 편하게 쏟아내 보세요. 제가 할 일로 정리해 드릴게요."))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) {
                add(ChatMessage.Ai("말씀하신 내용을 정리하고 있어요… 흩어진 생각들을 할 일 카드로 만들고 있으니 잠시만 기다려 주세요."))
                add(ChatMessage.Typing)
            }
            if (state.resultVisible) {
                val count = suggestionCards(state.mode, state.userText).size
                add(ChatMessage.ProcessingBadge)
                add(ChatMessage.Ai("말씀하신 내용을 ${count}개의 할 일 카드로 정리했어요. 확인 후 담아주세요."))
                add(ChatMessage.Confirmation)
            }
        }

        ChatMode.Split -> {
            if (state.splitTarget == null) {
                // Target rows render in the pinned bottom panel (§5 (a)).
                add(ChatMessage.Ai("어떤 할 일을 잘게 쪼개 볼까요? 아래에서 골라주세요."))
            } else {
                if (!state.fromContext) {
                    add(ChatMessage.User("‘${state.splitTarget}’를 더 작은 단계로 나눠줘요."))
                }
                if (!state.questionResolved) {
                    // Answer rows + 건너뛰기 render in the pinned bottom panel (§5).
                    add(ChatMessage.Ai("좋아요. 시작 전에 하나만요 — 지금 가장 막히는 부분이 있나요? 건너뛰어도 괜찮아요."))
                } else {
                    state.splitAnswer?.let { add(ChatMessage.User(it)) }
                    if (state.thinking) {
                        add(ChatMessage.Ai("‘${state.splitTarget}’를 작은 단계로 쪼개고 있어요…"))
                        add(ChatMessage.Typing)
                    }
                    if (state.resultVisible) {
                        val count = suggestionCards(state.mode, state.userText).size
                        add(ChatMessage.ProcessingBadge)
                        add(ChatMessage.Ai("‘${state.splitTarget}’를 ${count}단계로 나눴어요. 순서대로 하나씩 해봐요."))
                        add(ChatMessage.Confirmation)
                    }
                }
            }
        }

        ChatMode.QuickAdd -> {
            add(ChatMessage.Ai("해야 할 일을 한 문장으로 입력하면 제목과 예상 시간을 자동으로 정리해드릴게요 :)"))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) {
                add(ChatMessage.Ai("정리하고 있어요…"))
                add(ChatMessage.Typing)
            }
            if (state.resultVisible) {
                add(ChatMessage.ProcessingBadge)
                add(ChatMessage.Ai("이렇게 담아뒀어요. 예상 시간만 맞는지 확인하고 담아주세요."))
                add(ChatMessage.Confirmation)
            }
        }

        ChatMode.WhatNow -> {
            add(ChatMessage.Ai("지금 상황을 편하게 말해주세요. 새로 생긴 일이나 막히는 상황도 좋아요."))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) {
                add(ChatMessage.Ai("지금 할 만한 일을 골라볼게요…"))
                add(ChatMessage.Typing)
            }
            if (state.resultVisible) {
                add(ChatMessage.ProcessingBadge)
                add(ChatMessage.Ai("지금은 이거 하나면 충분해요."))
                add(ChatMessage.WhatNowPick)
            }
        }
    }
}
