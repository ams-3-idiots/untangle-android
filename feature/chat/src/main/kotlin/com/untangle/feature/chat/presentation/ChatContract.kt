package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.feature.chat.domain.model.Importance
import com.untangle.feature.chat.domain.model.SplitCandidate

/**
 * MVI contract for the Chat overlay (product spec v1 §4~7) — State, Intent and one-shot
 * SideEffect unified in a single file. Stays `internal` (vertical slice); only
 * [com.untangle.feature.chat.ChatSheet] is public.
 *
 * The overlay hosts the four AI modes ([ChatMode]) + the common confirmation UI. The AI transcript
 * is still a scripted mock (no real AI), but **담기 now persists** the checked cards as real todos
 * via [ChatViewModel]'s [com.untangle.feature.chat.domain.repository.ChatRepository] [#84]: intents
 * reduce [State], persist through the repository, or ask the host to dismiss ([SideEffect.Dismiss]).
 */
internal interface ChatContract {

    /**
     * Immutable snapshot the screen renders from. The visible transcript ([messages]) is
     * **derived** from these primitives via [chatScript]; only the primitives live in the
     * constructor so `StateFlow` re-emits on any meaningful change.
     *
     * @param mode active AI mode (or [ChatMode.None] = the mode-chip picker).
     * @param splitTarget Split (§5) target task title; null = show the target picker.
     * @param splitTargetId id (UUID string, #95) of the Split target todo (§5) — the `parentId`
     *   committed subtasks are filed under; null for a fresh (non-context) chat until a candidate
     *   is picked.
     * @param splitCandidates the real active top-level todos offered as Split targets (§5 (a)),
     *   loaded from the repository on init and kept fresh; empty when there are none.
     * @param fromContext Split entered via `ChatRoute.itemId` (context card mounted, picker
     *   skipped — §5 (b)). Distinguishes the auto-mounted target from a picker choice.
     * @param questionResolved Split clarify question answered or skipped (§5 skippable).
     * @param splitAnswer the chosen clarify answer, rendered as a user bubble; null when skipped.
     * @param userText the user's submitted turn (dump/sentence/situation) for BD/AD/CV; null
     *   until submitted. Also used as the QuickAdd card title.
     * @param thinking whether the typing indicator is shown (transient, before the result).
     * @param resultVisible whether the result (confirmation cards / WhatNow pick) is shown.
     * @param uncheckedCardIds confirmation cards the user unchecked (default = all checked).
     * @param cardDrafts per-card detail edits (§0.4 수정, #84 연장) keyed by card id — title + memo +
     *   importance + estimate; the committed values are [effectiveDraft] (draft ?: scripted card).
     *   Replaces the old title-only `editedTitles`.
     * @param detailCardId the confirmation card whose detail sheet is open (연필 tapped); null when
     *   no sheet is open.
     * @param cvRejectedFirst WhatNow (§7) asked for "다른 제안" once (the first pick is excluded).
     * @param sessionId chat session id [#91], generated once per sheet open ([Event.SessionStarted]
     *   from `onEnter`) and preserved across mode switches / flow resets (like [splitCandidates]).
     *   Sent with a report so the server can correlate it with the session.
     * @param thumbsUpIds AI message ids the user thumbed up [#91] (👍 toggle, visual only).
     * @param reportTargetId the AI message id whose report modal is open (👎 tapped) [#91]; non-null
     *   renders [com.untangle.core.ui.component.UntangleReportSheet] in `ChatScreen`, null = closed.
     */
    data class State(
        val mode: ChatMode = ChatMode.None,
        val splitTarget: String? = null,
        val splitTargetId: String? = null,
        val splitCandidates: List<SplitCandidate> = emptyList(),
        val fromContext: Boolean = false,
        val questionResolved: Boolean = false,
        val splitAnswer: String? = null,
        val userText: String? = null,
        val thinking: Boolean = false,
        val resultVisible: Boolean = false,
        val uncheckedCardIds: Set<String> = emptySet(),
        val cardDrafts: Map<String, CardDraft> = emptyMap(),
        val detailCardId: String? = null,
        val cvRejectedFirst: Boolean = false,
        val sessionId: String = "",
        val thumbsUpIds: Set<String> = emptySet(),
        val reportTargetId: String? = null,
    ) : BaseContract.State {

        /** Derived scripted transcript for the current state. */
        val messages: List<ChatMessage> get() = chatScript(this)

        /** The confirmation cards for the current mode, in flow order. */
        val visibleCards: List<SuggestionCard>
            get() = suggestionCards(mode, userText)

        /** Whether a confirmation card is currently checked (default checked). */
        fun isChecked(id: String): Boolean = id !in uncheckedCardIds

        /** Number of cards that will be committed by [Intent.Commit] (checked). */
        val commitCount: Int get() = visibleCards.count { isChecked(it.id) }

        /**
         * The values a card commits with — the user's detail draft if any, else the scripted card
         * seeded with an empty memo + MEDIUM importance (§0.4 수정, #84 연장).
         */
        fun effectiveDraft(card: SuggestionCard): CardDraft = cardDrafts[card.id]
            ?: CardDraft(
                title = card.title,
                memo = "",
                importance = Importance.MEDIUM,
                minutes = card.estimateMinutes,
            )

        /** The title a card commits with — the detail draft's title if any, else the scripted title. */
        fun effectiveTitle(card: SuggestionCard): String = effectiveDraft(card).title

        /** Whether the pinned 담기 CTA footer should be shown (BD/SP/AD result phase). */
        val showCommitBar: Boolean
            get() = resultVisible && mode in setOf(ChatMode.BrainDump, ChatMode.Split, ChatMode.QuickAdd)
    }

    /**
     * User inputs for the Chat overlay. All flows are mock scripts, so intents just reduce
     * [State] or ask the host to dismiss the overlay.
     */
    sealed interface Intent : BaseContract.Intent {

        /**
         * Sheet entered (fired once by [com.untangle.feature.chat.ChatSheet]); a non-null
         * [itemId] means Split-with-context (§5 (b) — picker skipped, target mounted, SP
         * auto-selected).
         */
        data class Enter(val itemId: String?) : Intent

        /** Mode chip tapped: switch to one of the four AI flows (§0.2). */
        data class SelectMode(val mode: ChatMode) : Intent

        /** Input-bar send: starts/advances the current mode's user turn (BD/AD/CV); inert otherwise. */
        data class Send(val text: String) : Intent

        /** Split: chose the target task from the picker (§5 (a)) — carries the real active todo. */
        data class PickSplitTarget(val candidate: SplitCandidate) : Intent

        /** Split: answered the clarify question (§5). */
        data class AnswerQuestion(val answer: String) : Intent

        /** Split: skipped the clarify question (§5 skippable). */
        data object SkipQuestion : Intent

        /** Confirmation: toggled a card's check (§0.4 확정 UI). */
        data class ToggleCard(val id: String) : Intent

        /** Confirmation: 연필 tapped on a card — open its detail sheet (§0.4 수정, #84 연장). */
        data class OpenCardDetail(val id: String) : Intent

        /** Confirmation: the card detail sheet was dismissed (§0.4 수정, #84 연장). */
        data object CloseCardDetail : Intent

        /** Confirmation: a card's detail draft changed (title/memo/importance/estimate — the committed values). */
        data class UpdateCardDraft(
            val id: String,
            val title: String,
            val memo: String,
            val importance: Importance,
            val minutes: Int?,
        ) : Intent

        /** Confirmation: [담기 (n)] — persist the checked cards as real todos and dismiss (§0.4 확정 원칙). */
        data object Commit : Intent

        /** WhatNow: 수락 the current pick (§7) → dismiss. */
        data object AcceptPick : Intent

        /** WhatNow: 다른 제안 — exclude this pick and re-suggest once (§7). */
        data object RequestAnotherPick : Intent

        /** Feedback: 👍 tapped on an AI message ([id]) — toggle the thumbs-up visual state [#91]. */
        data class ThumbsUp(val id: String) : Intent

        /** Feedback: 👎 tapped on an AI message ([id]) — open the report modal for it [#91]. */
        data class ReportMessage(val id: String) : Intent

        /**
         * Report modal 제출 [#91] — [typeIndex] indexes the report reason (aligned with
         * [com.untangle.feature.chat.domain.model.ReportType] order), [detailText] the optional
         * free-text (null when blank). Submits to the server and closes the modal.
         */
        data class SubmitReport(val typeIndex: Int, val detailText: String?) : Intent

        /** Report modal dismissed without submitting (스와이프/스크림/취소) [#91]. */
        data object DismissReport : Intent

        /** Header reset: return to the mode-chip picker. */
        data object Reset : Intent

        /** Header/host close: dismiss the overlay. */
        data object Close : Intent
    }

    /**
     * Reducer events — the "already happened" facts [ChatViewModel.reduce] turns into the next
     * [State]. Every state transition of the chat mock is declared here and applied only through
     * `dispatch`; nothing else mutates `uiState`. Names are past-tense facts, not commands.
     */
    sealed interface Event : BaseContract.ReducerEvent {

        /** A mode chip was selected (or reset to [ChatMode.None]) — restarts that mode's flow. */
        data class ModeSelected(val mode: ChatMode) : Event

        /** The sheet was entered with a context id → Split with the target ([id]/[title]) mounted (§5 (b)). */
        data class ContextEntered(val id: String, val title: String) : Event

        /** The Split target candidates (active todos) were (re)loaded from the repository (§5 (a)). */
        data class SplitCandidatesLoaded(val candidates: List<SplitCandidate>) : Event

        /** An input-bar turn (dump/sentence/situation) was submitted for BD/AD/CV (§4·§6·§7). */
        data class TurnSubmitted(val text: String) : Event

        /** A Split target task was chosen from the picker (§5 (a)) — [id] becomes the commit parentId. */
        data class SplitTargetPicked(val id: String, val title: String) : Event

        /** The Split clarify question was answered ([answer]) or skipped (null) — §5 skippable. */
        data class QuestionAnswered(val answer: String?) : Event

        /** A confirmation card's check was toggled (§0.4 확정 UI). */
        data class CardToggled(val id: String) : Event

        /** A card's detail sheet was opened (§0.4 수정, #84 연장). */
        data class CardDetailOpened(val id: String) : Event

        /** The card detail sheet was closed (§0.4 수정, #84 연장). */
        data object CardDetailClosed : Event

        /** A card's detail draft was updated (§0.4 수정, #84 연장) — the committed values. */
        data class CardDraftUpdated(val id: String, val draft: CardDraft) : Event

        /** WhatNow asked for "다른 제안" once — the first pick is excluded (§7). */
        data object AnotherPickRequested : Event

        /** A fresh chat session started (sheet opened) — carries the generated session id [#91]. */
        data class SessionStarted(val id: String) : Event

        /** An AI message's 👍 was toggled (added/removed from [State.thumbsUpIds]) [#91]. */
        data class ThumbsUpToggled(val id: String) : Event

        /** The report modal was opened for AI message [id] (👎 tapped) [#91]. */
        data class ReportOpened(val id: String) : Event

        /** The report modal was closed (submitted or dismissed) [#91]. */
        data object ReportClosed : Event

        /** The header reset returned to the idle mode-chip picker. */
        data object FlowReset : Event

        /** The typing indicator was shown (transient, before the result reveal). */
        data object ThinkingStarted : Event

        /** The scripted result (confirmation cards / WhatNow pick) was revealed. */
        data object ResultRevealed : Event
    }

    /**
     * One-shot effects collected once by [com.untangle.feature.chat.ChatSheet]. Chat is a
     * navigation leaf — it carries **no** NavKey and never references another feature; its
     * only outward effect is asking the host to dismiss the sheet.
     */
    sealed interface SideEffect : BaseContract.SideEffect {

        /** Ask the host (app-owned sheet) to dismiss the Chat overlay. */
        data object Dismiss : SideEffect

        /**
         * 담기 persisted the checked cards [#84] — the host shows [message] on the app snackbar and
         * dismisses the sheet in one shot (emitted after the repository write completes).
         */
        data class CommitDone(val message: String) : SideEffect

        /**
         * A report finished submitting [#91] — the host shows [message] on the app snackbar
         * (success or failure). Unlike [CommitDone] this does **not** dismiss the sheet: the modal
         * already closed via state ([Event.ReportClosed]); the conversation stays open.
         */
        data class ReportDone(val message: String) : SideEffect
    }
}
