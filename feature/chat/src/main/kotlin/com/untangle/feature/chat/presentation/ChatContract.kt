package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.feature.chat.domain.model.Importance
import com.untangle.feature.chat.domain.model.SplitCandidate

/**
 * MVI contract for the Chat overlay (product spec v1 §4~7 · Figma 정본 [Chat] flows) — State, Intent
 * and one-shot SideEffect unified in a single file. Stays `internal` (vertical slice); only
 * [com.untangle.feature.chat.ChatSheet] is public.
 *
 * The overlay hosts the four AI modes ([ChatMode]) + the common confirmation card. The AI transcript
 * is still a scripted mock (no real AI), but **저장/담기 persists** the result cards as real todos via
 * [ChatViewModel]'s [com.untangle.feature.chat.domain.repository.ChatRepository] [#84]. Per the Figma
 * 정본 the flow **continues in-conversation after saving** (echo bubble + "저장했어요" + "더 필요한 일이
 * 있으신가요?") instead of dismissing with a snackbar — [committed] gates that post-save phase.
 */
internal interface ChatContract {

    /**
     * Immutable snapshot the screen renders from. The visible transcript ([messages]) is
     * **derived** from these primitives via [chatScript]; only the primitives live in the
     * constructor so `StateFlow` re-emits on any meaningful change.
     *
     * @param mode active AI mode (or [ChatMode.None] = the idle greeting + mode-chip picker).
     * @param splitTarget confirmed Split (§5) target task title; null = show the target picker card.
     * @param splitTargetId id (UUID string, #95) of the confirmed Split target todo — the `parentId`
     *   committed subtasks are filed under; null until a target is confirmed.
     * @param splitCandidates the real active top-level todos offered as Split targets (§5 (a)),
     *   loaded from the repository on init and kept fresh; empty when there are none.
     * @param splitPickSelectionId the candidate tentatively **checked** in the picker card, before the
     *   user confirms with [Intent.ConfirmSplitTarget]; null = nothing checked yet (single-select).
     * @param fromContext Split entered via `ChatRoute.itemId` (context target mounted, picker
     *   skipped — §5 (b)). Distinguishes an auto-mounted target from a picker choice.
     * @param questionResolved Split schedule question answered (typed via the input bar — §5 정본).
     * @param splitAnswer the typed schedule answer, rendered as a user bubble; null until answered.
     * @param userText the user's submitted turn (dump/sentence/situation) for BD/AD/CV; null until
     *   submitted. Also seeds the QuickAdd card title.
     * @param thinking whether the typing indicator is shown (transient, before the result reveal).
     * @param resultVisible whether the result (confirmation card / WhatNow pick) is shown.
     * @param uncheckedCardIds BrainDump confirmation cards the user unchecked (default = all checked;
     *   QuickAdd/Split cards have no checkbox and are always saved).
     * @param deletedCardIds confirmation cards removed via the ⋯ 삭제하기 menu (§ Figma 196:21754).
     * @param cardDrafts per-card detail edits (§0.4 수정) keyed by card id — title + memo + importance
     *   + estimate; the committed values are [effectiveDraft] (draft ?: scripted card).
     * @param detailCardId the confirmation card whose edit sheet is open (연필 / ⋯ 수정); null when none.
     * @param cvRejectedFirst WhatNow (§7) asked for "다른 제안" once (the first pick is excluded).
     * @param committed the result was saved to Room; the flow now shows the post-save turns and the
     *   card is read-only (no double-save).
     * @param savedCount how many cards were saved (BrainDump/Split subtask count — post-save copy).
     * @param savedTitle the saved task's title (QuickAdd) or the Split target's title — post-save copy.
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
        val splitPickSelectionId: String? = null,
        val fromContext: Boolean = false,
        val questionResolved: Boolean = false,
        val splitAnswer: String? = null,
        val userText: String? = null,
        val thinking: Boolean = false,
        val resultVisible: Boolean = false,
        val uncheckedCardIds: Set<String> = emptySet(),
        val deletedCardIds: Set<String> = emptySet(),
        val cardDrafts: Map<String, CardDraft> = emptyMap(),
        val detailCardId: String? = null,
        val cvRejectedFirst: Boolean = false,
        val committed: Boolean = false,
        val savedCount: Int = 0,
        val savedTitle: String? = null,
        val sessionId: String = "",
        val thumbsUpIds: Set<String> = emptySet(),
        val reportTargetId: String? = null,
    ) : BaseContract.State {

        /** Derived scripted transcript for the current state. */
        val messages: List<ChatMessage> get() = chatScript(this)

        /** The confirmation cards for the current mode, in flow order, minus any 삭제된 cards. */
        val visibleCards: List<SuggestionCard>
            get() = suggestionCards(mode, userText).filter { it.id !in deletedCardIds }

        /** Whether a confirmation card is currently checked (default checked; BrainDump only). */
        fun isChecked(id: String): Boolean = id !in uncheckedCardIds

        /** Number of cards that will be committed by [Intent.Commit] (checked & not deleted). */
        val commitCount: Int get() = visibleCards.count { isChecked(it.id) }

        /** The candidate tentatively checked in the Split picker (before confirming), if any. */
        val splitPickSelection: SplitCandidate?
            get() = splitCandidates.firstOrNull { it.id == splitPickSelectionId }

        /**
         * The values a card commits with — the user's detail draft if any, else the scripted card
         * seeded with an empty memo + MEDIUM importance (§0.4 수정).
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
    }

    /**
     * User inputs for the Chat overlay. All flows are mock scripts, so intents just reduce
     * [State], persist through the repository, or ask the host to dismiss the overlay.
     */
    sealed interface Intent : BaseContract.Intent {

        /**
         * Sheet entered (fired once by [com.untangle.feature.chat.ChatSheet]); a non-null [itemId]
         * means Split-with-context (§5 (b) — picker skipped, target mounted, SP auto-selected).
         */
        data class Enter(val itemId: String?) : Intent

        /** Mode chip tapped: switch to one of the four AI flows (§0.2). */
        data class SelectMode(val mode: ChatMode) : Intent

        /**
         * Input-bar send: starts/advances the current mode's user turn (BD/AD/CV dump·sentence·
         * situation, or the Split schedule answer). Inert once a turn is already submitted.
         */
        data class Send(val text: String) : Intent

        /** Split: tentatively **checked** a candidate in the picker card (§5 (a) — single-select). */
        data class SelectSplitCandidate(val candidate: SplitCandidate) : Intent

        /** Split: [이 할 일 쪼개기] — confirm the checked candidate as the target (§5 (a)). */
        data object ConfirmSplitTarget : Intent

        /** Confirmation: toggled a BrainDump card's check (§0.4 확정 UI). */
        data class ToggleCard(val id: String) : Intent

        /** Confirmation: ⋯ 삭제하기 removed a card from the result (Figma 196:21754). */
        data class DeleteCard(val id: String) : Intent

        /** Confirmation: 연필 / ⋯ 수정하기 on a card — open its edit sheet (§0.4 수정). */
        data class OpenCardDetail(val id: String) : Intent

        /** Confirmation: the card edit sheet was dismissed. */
        data object CloseCardDetail : Intent

        /** Confirmation: a card's edit draft changed (title/memo/importance/estimate — committed values). */
        data class UpdateCardDraft(
            val id: String,
            val title: String,
            val memo: String,
            val importance: Importance,
            val minutes: Int?,
        ) : Intent

        /** Result: 다시 정리하기 / 다시 작성하기 / 다시 쪼개기 — clear the result and re-run this mode. */
        data object Regenerate : Intent

        /** Result: [이대로 저장하기] — persist the result cards as real todos, then continue in-conversation. */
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

        /** Header reset (처음으로): return to the idle greeting + mode-chip picker. */
        data object Reset : Intent

        /** Header/host close (X): dismiss the overlay. */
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

        /** A Split candidate was tentatively checked in the picker (§5 (a) — single-select). */
        data class SplitCandidateSelected(val id: String) : Event

        /** The checked Split candidate was confirmed as the target (§5 (a)) — [id] becomes the commit parentId. */
        data class SplitTargetConfirmed(val id: String, val title: String) : Event

        /** The Split schedule question was answered by free text ([text]) — §5 정본. */
        data class ScheduleAnswered(val text: String) : Event

        /** A BrainDump card's check was toggled (§0.4 확정 UI). */
        data class CardToggled(val id: String) : Event

        /** A card was removed via the ⋯ 삭제하기 menu (Figma 196:21754). */
        data class CardDeleted(val id: String) : Event

        /** A card's edit sheet was opened (§0.4 수정). */
        data class CardDetailOpened(val id: String) : Event

        /** The card edit sheet was closed. */
        data object CardDetailClosed : Event

        /** A card's edit draft was updated (§0.4 수정) — the committed values. */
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

        /** The header reset returned to the idle greeting + mode-chip picker. */
        data object FlowReset : Event

        /** The result was cleared to re-run the current mode (다시 정리/작성/쪼개기). */
        data object Regenerated : Event

        /** The typing indicator was shown (transient, before the result reveal). */
        data object ThinkingStarted : Event

        /** The scripted result (confirmation card / WhatNow pick) was revealed. */
        data object ResultRevealed : Event

        /** The result cards were persisted — the flow continues in the post-save phase (§ 정본). */
        data class Committed(val count: Int, val title: String?) : Event
    }

    /**
     * One-shot effects collected once by [com.untangle.feature.chat.ChatSheet]. Chat is a
     * navigation leaf — it carries **no** NavKey and never references another feature. Since the
     * Figma 정본 keeps the conversation open after 저장 (in-conversation confirmation), 담기 no longer
     * emits a dismiss (no [CommitDone] — the post-save phase is state-driven [#100]); only
     * Close / AcceptPick / the 0-card discard emit [Dismiss]. A submitted report surfaces a snackbar
     * via [ReportDone] **without** dismissing (the modal already closed via state) [#91].
     */
    sealed interface SideEffect : BaseContract.SideEffect {

        /** Ask the host (app-owned sheet) to dismiss the Chat overlay. */
        data object Dismiss : SideEffect

        /**
         * A report finished submitting [#91] — the host shows [message] on the app snackbar
         * (success or failure). Does **not** dismiss the sheet: the modal already closed via state
         * ([Event.ReportClosed]); the conversation stays open.
         */
        data class ReportDone(val message: String) : SideEffect
    }
}
