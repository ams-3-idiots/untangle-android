package com.untangle.feature.chat.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Chat MVI ViewModel (product spec v1 §4~7). Inherits the project's own [BaseViewModel]
 * (core:common) — no external MVI library, and no data layer: every flow is a fixed mock
 * script ([chatScript]), so intents route to reducer [ChatContract.Event]s (applied through
 * [dispatch]) or emit the one-shot [ChatContract.SideEffect.Dismiss] that asks the app-owned
 * sheet to close. Dependency-free (`@Inject constructor()`), as chat has no repository.
 *
 * State transitions live only in [reduce] — the single mutation point (#71); [handleIntent]
 * just routes each intent to a past-tense fact. Chat is a navigation leaf (rendered inside an
 * app-owned sheet): it never navigates and never references another feature. The `itemId` for
 * a context-aware Split (§5 (b)) arrives once via [ChatContract.Intent.Enter] (the overlay is
 * not a NavDisplay entry, so there is no SavedStateHandle to read it from) — [entered] guards
 * against re-init on config change.
 *
 * The typing indicator → result transition is a short [viewModelScope] delay; the reveal is
 * guarded so a [ChatContract.Intent.Reset]/mode change during the delay cancels it cleanly.
 */
@HiltViewModel
internal class ChatViewModel @Inject constructor() :
    BaseViewModel<ChatContract.State, ChatContract.Intent, ChatContract.Event, ChatContract.SideEffect>(
        ChatContract.State(),
    ) {

    /** One-time init guard: survives config changes (ViewModel instance persists). */
    private var entered = false

    override fun handleIntent(intent: ChatContract.Intent) {
        when (intent) {
            is ChatContract.Intent.Enter -> onEnter(intent.itemId)

            is ChatContract.Intent.SelectMode ->
                dispatch(ChatContract.Event.ModeSelected(intent.mode))

            is ChatContract.Intent.Send -> onSend(intent.text)

            is ChatContract.Intent.PickSplitTarget ->
                dispatch(ChatContract.Event.SplitTargetPicked(intent.title))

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

            is ChatContract.Intent.ExcludeCard ->
                dispatch(ChatContract.Event.CardExcluded(intent.id))

            ChatContract.Intent.RequestAnotherPick ->
                dispatch(ChatContract.Event.AnotherPickRequested)

            ChatContract.Intent.Reset ->
                dispatch(ChatContract.Event.FlowReset)

            ChatContract.Intent.Commit,
            ChatContract.Intent.AcceptPick,
            ChatContract.Intent.Close ->
                setSideEffect(ChatContract.SideEffect.Dismiss)
        }
    }

    override fun reduce(state: ChatContract.State, event: ChatContract.Event): ChatContract.State =
        when (event) {
            // A mode chip (or reset to None) restarts that mode's flow from a clean slate.
            is ChatContract.Event.ModeSelected -> ChatContract.State(mode = event.mode)

            is ChatContract.Event.ContextEntered ->
                ChatContract.State(mode = ChatMode.Split, splitTarget = event.itemId, fromContext = true)

            // From idle, typing starts a brain dump (§4); mid-flow it fills the current turn.
            is ChatContract.Event.TurnSubmitted ->
                if (state.mode == ChatMode.None) {
                    ChatContract.State(mode = ChatMode.BrainDump, userText = event.text)
                } else {
                    state.copy(userText = event.text)
                }

            is ChatContract.Event.SplitTargetPicked ->
                state.copy(splitTarget = event.title, fromContext = false)

            is ChatContract.Event.QuestionAnswered ->
                state.copy(questionResolved = true, splitAnswer = event.answer)

            is ChatContract.Event.CardToggled ->
                state.copy(uncheckedCardIds = state.uncheckedCardIds.toggle(event.id))

            is ChatContract.Event.CardExcluded ->
                state.copy(excludedCardIds = state.excludedCardIds + event.id)

            ChatContract.Event.AnotherPickRequested -> state.copy(cvRejectedFirst = true)

            ChatContract.Event.FlowReset -> ChatContract.State()

            ChatContract.Event.ThinkingStarted -> state.copy(thinking = true, resultVisible = false)

            ChatContract.Event.ResultRevealed -> state.copy(thinking = false, resultVisible = true)
        }

    /** First-composition init. Context entry (§5 (b)) → Split with the target mounted. */
    private fun onEnter(itemId: String?) {
        if (entered) return
        entered = true
        if (itemId != null) dispatch(ChatContract.Event.ContextEntered(itemId))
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
