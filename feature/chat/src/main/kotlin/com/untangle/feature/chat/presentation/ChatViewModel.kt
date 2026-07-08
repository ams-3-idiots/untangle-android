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
 * Chat MVI ViewModel (product spec v1 §4~7). Inherits the project's own [BaseViewModel]
 * (core:common) — no external MVI library. The AI transcript is still a fixed mock script
 * ([chatScript]), but 담기 now **persists real todos** [#84]: it is backed by [ChatRepository]
 * (Room = SSOT), which supplies the live Split target candidates (§5 (a)), resolves a
 * context-entered target's title (§5 (b)), and writes the checked confirmation cards.
 *
 * State transitions live only in [reduce] — the single mutation point (#71); [handleIntent] routes
 * each intent to a past-tense fact or a repository call. Chat is a navigation leaf (rendered inside
 * an app-owned sheet): it never navigates and never references another feature. The `itemId` for a
 * context-aware Split arrives via [ChatContract.Intent.Enter] (the overlay is not a NavDisplay
 * entry, so there is no SavedStateHandle to read it from). Because this overlay VM persists across
 * sheet open/close, [onEnter] resets state on every open (see the once-per-open guard in
 * [com.untangle.feature.chat.ChatSheet]) — a config change keeps the conversation, a re-open starts
 * fresh.
 *
 * The typing indicator → result transition is a short [viewModelScope] delay; the reveal is guarded
 * so a [ChatContract.Intent.Reset]/mode change during the delay cancels it cleanly.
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

            is ChatContract.Intent.PickSplitTarget ->
                dispatch(ChatContract.Event.SplitTargetPicked(intent.candidate.id, intent.candidate.title))

            is ChatContract.Intent.AnswerQuestion -> {
                dispatch(ChatContract.Event.QuestionAnswered(intent.answer))
                revealAfterThinking(ChatMode.Split)
            }

            ChatContract.Intent.SkipQuestion -> {
                dispatch(ChatContract.Event.QuestionAnswered(null))
                revealAfterThinking(ChatMode.Split)
            }

            is ChatContract.Intent.ToggleCard ->
                dispatch(ChatContract.Event.CardToggled(intent.id))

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
            // A mode chip (or reset to None) restarts that mode's flow — but the loaded Split
            // candidates are session data, not flow state, so they are preserved across the reset.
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

            is ChatContract.Event.SplitTargetPicked ->
                state.copy(splitTarget = event.title, splitTargetId = event.id, fromContext = false)

            is ChatContract.Event.QuestionAnswered ->
                state.copy(questionResolved = true, splitAnswer = event.answer)

            is ChatContract.Event.CardToggled ->
                state.copy(uncheckedCardIds = state.uncheckedCardIds.toggle(event.id))

            is ChatContract.Event.CardDetailOpened ->
                state.copy(detailCardId = event.id)

            ChatContract.Event.CardDetailClosed ->
                state.copy(detailCardId = null)

            is ChatContract.Event.CardDraftUpdated ->
                state.copy(cardDrafts = state.cardDrafts + (event.id to event.draft))

            ChatContract.Event.AnotherPickRequested -> state.copy(cvRejectedFirst = true)

            ChatContract.Event.FlowReset -> ChatContract.State(splitCandidates = state.splitCandidates)

            ChatContract.Event.ThinkingStarted -> state.copy(thinking = true, resultVisible = false)

            ChatContract.Event.ResultRevealed -> state.copy(thinking = false, resultVisible = true)
        }

    /**
     * Sheet-open init (fired once per open by [com.untangle.feature.chat.ChatSheet]). The overlay VM
     * persists across open/close (Chat is an app-owned sheet, not a NavDisplay entry), so each open
     * starts by clearing leftover state from the previous conversation with [ChatContract.Event.FlowReset]
     * (which preserves the ambient `splitCandidates` active-task flow) — this is what prevents a
     * committed card set / stale context from re-appearing on re-entry. A non-null [itemId] means the
     * user tapped [쪼개기] on a todo (§5 (b)): it is the target todo's id, so resolve its title from
     * the repository and mount the context card. A null (or unparseable) id is a fresh chat.
     */
    private fun onEnter(itemId: String?) {
        dispatch(ChatContract.Event.FlowReset)
        val id = itemId?.toLongOrNull()
        if (id != null) {
            viewModelScope.launch {
                val title = repository.getSplitTargetTitle(id) ?: "이 할 일"
                dispatch(ChatContract.Event.ContextEntered(id, title))
            }
        }
    }

    /**
     * 담기 [#84] — persist the checked confirmation cards as real todos, then dismiss with a
     * snackbar in one shot. BrainDump/QuickAdd commit top-level tasks; Split commits subtasks under
     * [ChatContract.State.splitTargetId] (list order = run order, `sortedBy` the card order). The
     * committed values (title/memo/importance/estimate) are the card's detail draft if any
     * ([ChatContract.State.effectiveDraft], #84 연장). The write
     * runs in [viewModelScope]; only after it completes is the single [ChatContract.SideEffect.CommitDone]
     * emitted, so the host's snackbar + dismiss can't race the persistence. An empty check set is a
     * defensive dismiss (the UI dialog handles the 0-card case first).
     */
    private fun onCommit() {
        val s = currentState
        val checked = s.visibleCards.filter { s.isChecked(it.id) }
        if (checked.isEmpty()) {
            setSideEffect(ChatContract.SideEffect.Dismiss)
            return
        }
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
        val raw = s.userText
        viewModelScope.launch {
            repository.commit(items, parentId, raw)
            setSideEffect(ChatContract.SideEffect.CommitDone("할 일 ${items.size}개를 담았어요"))
        }
    }

    /**
     * Input-bar send. From the idle picker or a BD/AD/CV awaiting state this submits the
     * user's turn and kicks off the typing-indicator → result reveal. In every other phase
     * (Split, or an already-submitted turn) it is inert.
     */
    private fun onSend(text: String) {
        val mode = currentState.mode
        val alreadySubmitted = currentState.userText != null
        when {
            mode == ChatMode.None -> {
                // Typing from idle starts a brain dump with the typed text (§4).
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.BrainDump)
            }
            mode == ChatMode.BrainDump && !alreadySubmitted -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.BrainDump)
            }
            mode == ChatMode.QuickAdd && !alreadySubmitted -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.QuickAdd)
            }
            mode == ChatMode.WhatNow && !alreadySubmitted -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.WhatNow)
            }
            // Split (chip-driven) and post-result edits: inert.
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
