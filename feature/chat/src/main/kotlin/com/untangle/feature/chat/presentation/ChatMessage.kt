package com.untangle.feature.chat.presentation

import com.untangle.feature.chat.domain.model.Importance

/**
 * The four AI co-planning **modes** the Chat overlay offers (product spec v1 §4~7) plus the
 * idle [None] state (empty transcript — the greeting title + mode chips render as a panel
 * pinned above the input bar, see `ChatScreen`). Each mode runs a fixed scripted flow — there is no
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
 * Interactive option pickers (idle mode chips, Split target/answer rows) are **not**
 * transcript items: they render as a state-derived panel pinned above the input bar
 * (see `ChatScreen`). Feature-local, `internal`.
 */
internal sealed interface ChatMessage {

    /**
     * AI co-planner bubble (left-aligned, `background.darkgray` grey). Carries a **deterministic**
     * [id] (mode + step, e.g. `"bd_result"`) so the 👍/👎 feedback actions [#91] have a stable key
     * even though the transcript is a derived list [chatScript] recomputed on every render — the
     * thumbs-up toggle set and the report target key off this [id] (never an index or random value).
     */
    data class Ai(val id: String, val text: String) : ChatMessage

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
 * Option pickers (idle mode chips, Split target/answer rows) are not part of the
 * transcript — `ChatScreen` derives them from [state] as a panel pinned above the input
 * bar, so [ChatMode.None] yields an empty list (§0.2 진입 시 인사 + 칩 4개 = pinned panel).
 */
internal fun chatScript(state: ChatContract.State): List<ChatMessage> = buildList {
    when (state.mode) {
        // Idle: empty transcript — the greeting + mode chips are the pinned bottom panel.
        ChatMode.None -> Unit

        ChatMode.BrainDump -> {
            add(ChatMessage.Ai("bd_intro", "머릿속에 있는 생각을 편하게 쏟아내 보세요. 제가 할 일로 정리해 드릴게요."))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) {
                add(ChatMessage.Ai("bd_thinking", "말씀하신 내용을 정리하고 있어요… 흩어진 생각들을 할 일 카드로 만들고 있으니 잠시만 기다려 주세요."))
                add(ChatMessage.Typing)
            }
            if (state.resultVisible) {
                val count = suggestionCards(state.mode, state.userText).size
                add(ChatMessage.ProcessingBadge)
                add(ChatMessage.Ai("bd_result", "말씀하신 내용을 ${count}개의 할 일 카드로 정리했어요. 확인 후 담아주세요."))
                add(ChatMessage.Confirmation)
            }
        }

        ChatMode.Split -> {
            if (state.splitTarget == null) {
                // Target rows render in the pinned bottom panel (§5 (a)).
                add(ChatMessage.Ai("sp_target_prompt", "어떤 할 일을 잘게 쪼개 볼까요? 아래에서 골라주세요."))
            } else {
                if (!state.fromContext) {
                    add(ChatMessage.User("‘${state.splitTarget}’를 더 작은 단계로 나눠줘요."))
                }
                if (!state.questionResolved) {
                    // Answer rows + 건너뛰기 render in the pinned bottom panel (§5).
                    add(ChatMessage.Ai("sp_question", "좋아요. 시작 전에 하나만요 — 지금 가장 막히는 부분이 있나요? 건너뛰어도 괜찮아요."))
                } else {
                    state.splitAnswer?.let { add(ChatMessage.User(it)) }
                    if (state.thinking) {
                        add(ChatMessage.Ai("sp_thinking", "‘${state.splitTarget}’를 작은 단계로 쪼개고 있어요…"))
                        add(ChatMessage.Typing)
                    }
                    if (state.resultVisible) {
                        val count = suggestionCards(state.mode, state.userText).size
                        add(ChatMessage.ProcessingBadge)
                        add(ChatMessage.Ai("sp_result", "‘${state.splitTarget}’를 ${count}단계로 나눴어요. 순서대로 하나씩 해봐요."))
                        add(ChatMessage.Confirmation)
                    }
                }
            }
        }

        ChatMode.QuickAdd -> {
            add(ChatMessage.Ai("ad_intro", "한 문장으로 말해주세요. 제가 할 일로 만들어 드릴게요."))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) {
                add(ChatMessage.Ai("ad_thinking", "정리하고 있어요…"))
                add(ChatMessage.Typing)
            }
            if (state.resultVisible) {
                add(ChatMessage.ProcessingBadge)
                add(ChatMessage.Ai("ad_result", "이렇게 담아뒀어요. 예상 시간만 맞는지 확인하고 담아주세요."))
                add(ChatMessage.Confirmation)
            }
        }

        ChatMode.WhatNow -> {
            add(ChatMessage.Ai("cv_intro", "지금 상황을 편하게 말해주세요. 새로 생긴 일이나 막히는 상황도 좋아요."))
            state.userText?.let { add(ChatMessage.User(it)) }
            if (state.thinking) {
                add(ChatMessage.Ai("cv_thinking", "지금 할 만한 일을 골라볼게요…"))
                add(ChatMessage.Typing)
            }
            if (state.resultVisible) {
                add(ChatMessage.ProcessingBadge)
                add(ChatMessage.Ai("cv_result", "지금은 이거 하나면 충분해요."))
                add(ChatMessage.WhatNowPick)
            }
        }
    }
}

/**
 * Serializes the transcript into the human-readable text sent with a report [#91] — one line per
 * text turn (`"AI: …"` / `"사용자: …"`), the reported AI line prefixed with `"[신고 대상] "`.
 * Non-text markers (typing indicator, processing badge, confirmation / WhatNow cards) are omitted.
 * Pure — the ViewModel calls it at submit time with the current [messages] and [targetId].
 */
internal fun serializeTranscript(messages: List<ChatMessage>, targetId: String?): String =
    messages.mapNotNull { message ->
        when (message) {
            is ChatMessage.Ai ->
                (if (message.id == targetId) "[신고 대상] " else "") + "AI: ${message.text}"
            is ChatMessage.User -> "사용자: ${message.text}"
            ChatMessage.Typing,
            ChatMessage.ProcessingBadge,
            ChatMessage.Confirmation,
            ChatMessage.WhatNowPick,
            -> null
        }
    }.joinToString("\n")
