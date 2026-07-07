package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract

/**
 * MVI contract for the chat screen (DESIGN-SPEC §3) — State, Intent and one-shot SideEffect
 * unified in a single file. Stays `internal` (vertical slice); only
 * [com.untangle.feature.chat.ChatSheet] is public.
 */
internal interface ChatContract {

    /**
     * Immutable snapshot the screen renders from.
     *
     * The visible transcript ([messages]) is **derived** from these primitive fields via
     * [chatScript]; only the primitives live in the constructor so `StateFlow` re-emits on
     * any meaningful change. Chat is a mock — no data layer, no persistence.
     *
     * @param currentFlow active scripted co-planning flow (or [ChatFlow.None] = picker).
     * @param context the item under discussion, shown in the header context card.
     * @param splitAnswered whether the split flow's "가장 막히는 부분" chip was chosen.
     * @param splitAnswer the chosen split answer (rendered as a user bubble); null until answered.
     * @param userDump text typed into the input bar to start a brain dump (mock).
     */
    data class State(
        val currentFlow: ChatFlow = ChatFlow.None,
        val context: String = DEFAULT_CONTEXT,
        val splitAnswered: Boolean = false,
        val splitAnswer: String? = null,
        val userDump: String? = null,
    ) : BaseContract.State {

        /** Derived scripted transcript for the current flow. */
        val messages: List<ChatMessage> get() = chatScript(this)
    }

    /**
     * User inputs for the chat screen. All flows are mock scripts, so intents just reduce
     * state ([State.currentFlow]/[State.splitAnswered]) or ask the host to dismiss the overlay.
     */
    sealed interface Intent : BaseContract.Intent {

        /** Task picker (or specify's "쪼개기" button): switch to a scripted flow. */
        data class PickTask(val flow: ChatFlow) : Intent

        /** Input-bar send (mock): from the picker this starts a brain dump; otherwise inert. */
        data class Send(val text: String) : Intent

        /** Split flow: user picked "가장 막히는 부분" → reveal the first-step card. */
        data class SplitAnswer(val answer: String) : Intent

        /** Split flow: "첫 단계만 시작" → apply (mock) and dismiss the overlay. */
        data object ApplySplit : Intent

        /** Any flow's primary/save button (오늘에 올리기 · 정리함에 저장 · 이대로 적용) → dismiss. */
        data object Apply : Intent

        /** Split "더 가볍게": re-open the answer chips (clear the chosen answer). */
        data object Soften : Intent

        /** Header reset (or a flow's "수정"): return to the intro/task picker. */
        data object Reset : Intent

        /** Header back: dismiss the overlay. */
        data object Close : Intent
    }

    /**
     * Reducer events — the "already happened" facts [ChatViewModel.reduce] turns into the next
     * [State]. Every state transition of the chat mock is declared here and applied only through
     * `dispatch`; nothing else mutates `uiState`. Names are past-tense facts, not commands.
     */
    sealed interface Event : BaseContract.ReducerEvent {

        /** A scripted flow was chosen from the task picker (resets the split answer). */
        data class FlowPicked(val flow: ChatFlow) : Event

        /** A brain dump began from the idle picker (mock: input-bar send with no active flow). */
        data class BrainDumpStarted(val text: String) : Event

        /** The split flow's "가장 막히는 부분" chip was answered → reveal the first-step card. */
        data class SplitAnswered(val answer: String) : Event

        /** The split flow's "더 가볍게" re-opened the answer chips (cleared the chosen answer). */
        data object SplitSoftened : Event

        /** The header reset (or a flow's "수정") returned to the intro/task picker. */
        data object FlowReset : Event
    }

    /**
     * One-shot effects collected once by [com.untangle.feature.chat.ChatSheet]. Chat is a
     * navigation leaf — it carries **no** NavKey and never references another feature; its
     * only outward effect is asking the host to dismiss the sheet.
     */
    sealed interface SideEffect : BaseContract.SideEffect {

        /** Ask the host (app-owned sheet) to dismiss the chat sheet. */
        data object Dismiss : SideEffect
    }
}
