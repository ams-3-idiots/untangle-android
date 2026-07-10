package com.untangle.feature.chat.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.repository.ChatRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Chat MVI ViewModel (product spec v1 §4~7 · Figma 정본 [Chat] flows). Inherits the project's own
 * [BaseViewModel] (core:common) — no external MVI library. The AI transcript is a fixed mock script
 * ([chatScript]), but 저장/담기 **persists real todos** [#84]: it is backed by [ChatRepository]
 * (Room = SSOT), which supplies the live Split target candidates (§5 (a)), resolves a
 * context-entered target's title (§5 (b)), and writes the result cards. Per the Figma 정본 the
 * conversation **continues after saving** ([ChatContract.Event.Committed]) rather than dismissing.
 *
 * State transitions live only in [reduce] — the single mutation point (#71); [handleIntent] routes
 * each intent to a past-tense fact or a repository call. Chat is a navigation leaf (rendered inside
 * an app-owned sheet): it never navigates and never references another feature. The `itemId` for a
 * context-aware Split arrives via [ChatContract.Intent.Enter]. Because this overlay VM persists
 * across sheet open/close, [onEnter] resets state on every open (see the once-per-open guard in
 * [com.untangle.feature.chat.ChatSheet]).
 */
@HiltViewModel
internal class ChatViewModel @Inject constructor(
    private val repository: ChatRepository,
) : BaseViewModel<ChatContract.State, ChatContract.Intent, ChatContract.Event, ChatContract.SideEffect>(
    ChatContract.State(),
) {

    init {
        // Keep the Split target picker fed with the live active todos (§5 (a)) — the SSOT Flow
        // re-emits, so a just-committed subtask parent still shows up in a later Split.
        viewModelScope.launch {
            repository.observeSplitCandidates().collect { candidates ->
                dispatch(ChatContract.Event.SplitCandidatesLoaded(candidates))
            }
        }
    }

    override fun handleIntent(intent: ChatContract.Intent) {
        when (intent) {
            is ChatContract.Intent.Enter -> onEnter(intent.itemId)

            is ChatContract.Intent.SelectMode ->
                dispatch(ChatContract.Event.ModeSelected(intent.mode))

            is ChatContract.Intent.Send -> onSend(intent.text)

            is ChatContract.Intent.SelectSplitCandidate ->
                dispatch(ChatContract.Event.SplitCandidateSelected(intent.candidate.id))

            ChatContract.Intent.ConfirmSplitTarget -> onConfirmSplitTarget()

            is ChatContract.Intent.ToggleCard ->
                dispatch(ChatContract.Event.CardToggled(intent.id))

            is ChatContract.Intent.DeleteCard ->
                dispatch(ChatContract.Event.CardDeleted(intent.id))

            is ChatContract.Intent.OpenCardDetail ->
                dispatch(ChatContract.Event.CardDetailOpened(intent.id))

            ChatContract.Intent.CloseCardDetail ->
                dispatch(ChatContract.Event.CardDetailClosed)

            is ChatContract.Intent.UpdateCardDraft ->
                dispatch(
                    ChatContract.Event.CardDraftUpdated(
                        id = intent.id,
                        draft = CardDraft(intent.title, intent.memo, intent.importance, intent.minutes),
                    ),
                )

            ChatContract.Intent.Regenerate ->
                dispatch(ChatContract.Event.Regenerated)

            ChatContract.Intent.RequestAnotherPick ->
                dispatch(ChatContract.Event.AnotherPickRequested)

            ChatContract.Intent.Reset ->
                dispatch(ChatContract.Event.FlowReset)

            ChatContract.Intent.Commit -> onCommit()

            ChatContract.Intent.AcceptPick,
            ChatContract.Intent.Close ->
                setSideEffect(ChatContract.SideEffect.Dismiss)
        }
    }

    override fun reduce(state: ChatContract.State, event: ChatContract.Event): ChatContract.State =
        when (event) {
            // A mode chip (or reset to None) restarts that mode's flow — the loaded Split candidates
            // are session data, not flow state, so they are preserved across the reset.
            is ChatContract.Event.ModeSelected ->
                ChatContract.State(mode = event.mode, splitCandidates = state.splitCandidates)

            is ChatContract.Event.ContextEntered ->
                ChatContract.State(
                    mode = ChatMode.Split,
                    splitTarget = event.title,
                    splitTargetId = event.id,
                    fromContext = true,
                    splitCandidates = state.splitCandidates,
                )

            is ChatContract.Event.SplitCandidatesLoaded ->
                state.copy(splitCandidates = event.candidates)

            // From idle, typing starts a brain dump (§4); mid-flow it fills the current turn.
            is ChatContract.Event.TurnSubmitted ->
                if (state.mode == ChatMode.None) {
                    ChatContract.State(
                        mode = ChatMode.BrainDump,
                        userText = event.text,
                        splitCandidates = state.splitCandidates,
                    )
                } else {
                    state.copy(userText = event.text)
                }

            is ChatContract.Event.SplitCandidateSelected ->
                state.copy(splitPickSelectionId = event.id)

            is ChatContract.Event.SplitTargetConfirmed ->
                state.copy(
                    splitTarget = event.title,
                    splitTargetId = event.id,
                    fromContext = false,
                    splitPickSelectionId = null,
                )

            is ChatContract.Event.ScheduleAnswered ->
                state.copy(questionResolved = true, splitAnswer = event.text)

            is ChatContract.Event.CardToggled ->
                state.copy(uncheckedCardIds = state.uncheckedCardIds.toggle(event.id))

            is ChatContract.Event.CardDeleted ->
                state.copy(deletedCardIds = state.deletedCardIds + event.id, detailCardId = null)

            is ChatContract.Event.CardDetailOpened ->
                state.copy(detailCardId = event.id)

            ChatContract.Event.CardDetailClosed ->
                state.copy(detailCardId = null)

            is ChatContract.Event.CardDraftUpdated ->
                state.copy(cardDrafts = state.cardDrafts + (event.id to event.draft))

            ChatContract.Event.AnotherPickRequested -> state.copy(cvRejectedFirst = true)

            ChatContract.Event.FlowReset -> ChatContract.State(splitCandidates = state.splitCandidates)

            // 다시 정리/작성/쪼개기 — clear the result (and the per-card edits) and re-run this mode.
            ChatContract.Event.Regenerated -> when (state.mode) {
                ChatMode.BrainDump, ChatMode.QuickAdd, ChatMode.WhatNow ->
                    state.copy(
                        userText = null,
                        thinking = false,
                        resultVisible = false,
                        committed = false,
                        uncheckedCardIds = emptySet(),
                        deletedCardIds = emptySet(),
                        cardDrafts = emptyMap(),
                        cvRejectedFirst = false,
                    )
                ChatMode.Split ->
                    state.copy(
                        splitAnswer = null,
                        questionResolved = false,
                        thinking = false,
                        resultVisible = false,
                        committed = false,
                        deletedCardIds = emptySet(),
                        cardDrafts = emptyMap(),
                    )
                ChatMode.None -> state
            }

            ChatContract.Event.ThinkingStarted -> state.copy(thinking = true, resultVisible = false)

            ChatContract.Event.ResultRevealed -> state.copy(thinking = false, resultVisible = true)

            is ChatContract.Event.Committed ->
                state.copy(
                    committed = true,
                    savedCount = event.count,
                    savedTitle = event.title,
                    detailCardId = null,
                )
        }

    /**
     * Sheet-open init (fired once per open by [com.untangle.feature.chat.ChatSheet]). The overlay VM
     * persists across open/close, so each open starts by clearing leftover state with
     * [ChatContract.Event.FlowReset] (which preserves the ambient `splitCandidates`). A non-null
     * [itemId] means the user tapped [쪼개기] on a todo (§5 (b)): it IS the target todo's UUID id
     * (#95), so resolve its title and mount the context card. A null id is a fresh chat.
     */
    private fun onEnter(itemId: String?) {
        dispatch(ChatContract.Event.FlowReset)
        if (itemId != null) {
            viewModelScope.launch {
                val title = repository.getSplitTargetTitle(itemId) ?: "이 할 일"
                dispatch(ChatContract.Event.ContextEntered(itemId, title))
            }
        }
    }

    /** Split: [이 할 일 쪼개기] — commit the tentatively-checked candidate as the target (§5 (a)). */
    private fun onConfirmSplitTarget() {
        val sel = currentState.splitPickSelection ?: return
        dispatch(ChatContract.Event.SplitTargetConfirmed(sel.id, sel.title))
    }

    /**
     * 저장/담기 [#84] — persist the result cards as real todos, then continue in-conversation (Figma
     * 정본: no dismiss/snackbar). BrainDump/QuickAdd commit top-level tasks; Split commits subtasks
     * under [ChatContract.State.splitTargetId] (list order = run order). The committed values come
     * from each card's detail draft (§0.4 수정). The write runs in [viewModelScope]; only after it
     * completes is [ChatContract.Event.Committed] dispatched, so the post-save turns can't race the
     * persistence. An empty check set is a defensive no-op (the 0-card dialog handles it first).
     */
    private fun onCommit() {
        val s = currentState
        val checked = s.visibleCards.filter { s.isChecked(it.id) }
        if (checked.isEmpty()) return
        val parentId = if (s.mode == ChatMode.Split) s.splitTargetId else null
        val items = checked.sortedBy { it.order ?: 0 }
            .map { card ->
                val d = s.effectiveDraft(card)
                CommittedTask(
                    title = d.title,
                    memo = d.memo.ifBlank { null },
                    importance = d.importance,
                    estimatedMinutes = d.minutes,
                )
            }
        val raw = if (s.mode == ChatMode.Split) s.splitAnswer else s.userText
        // Post-save copy: QuickAdd echoes the saved title; Split names the parent; BrainDump the count.
        val savedTitle = when (s.mode) {
            ChatMode.QuickAdd -> items.firstOrNull()?.title
            ChatMode.Split -> s.splitTarget
            else -> null
        }
        viewModelScope.launch {
            repository.commit(items, parentId, raw)
            dispatch(ChatContract.Event.Committed(items.size, savedTitle))
        }
    }

    /**
     * Input-bar send. From the idle picker / a BD·AD·CV awaiting state this submits the user's turn;
     * during Split's schedule question it submits the typed answer (§5 정본). After a save, typing a
     * new line starts a fresh brain dump (더 필요한 일 → 새 대화). Otherwise inert.
     */
    private fun onSend(text: String) {
        val s = currentState
        when {
            // Post-save "더 필요한 일" → a fresh brain dump with the typed text.
            s.committed -> {
                dispatch(ChatContract.Event.FlowReset)
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.BrainDump)
            }
            s.mode == ChatMode.None -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.BrainDump)
            }
            s.mode == ChatMode.BrainDump && s.userText == null -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.BrainDump)
            }
            s.mode == ChatMode.QuickAdd && s.userText == null -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.QuickAdd)
            }
            s.mode == ChatMode.WhatNow && s.userText == null -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.WhatNow)
            }
            // Split: typing answers the schedule question (target chosen, not yet answered).
            s.mode == ChatMode.Split && s.splitTarget != null && !s.questionResolved -> {
                dispatch(ChatContract.Event.ScheduleAnswered(text))
                revealAfterThinking(ChatMode.Split)
            }
            else -> Unit
        }
    }

    /**
     * Show the typing indicator, then after a short delay reveal the result. Guarded on the
     * launching [mode] and the `thinking` flag so a Reset/mode change during the delay does
     * not leak a stale result into the new state.
     */
    private fun revealAfterThinking(mode: ChatMode) {
        dispatch(ChatContract.Event.ThinkingStarted)
        viewModelScope.launch {
            delay(THINKING_MILLIS)
            if (currentState.mode == mode && currentState.thinking) {
                dispatch(ChatContract.Event.ResultRevealed)
            }
        }
    }

    private fun Set<String>.toggle(id: String): Set<String> =
        if (id in this) this - id else this + id

    private companion object {
        /** Mock "AI is thinking" dwell before the result appears. */
        const val THINKING_MILLIS = 1100L
    }
}
