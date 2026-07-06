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
 * script ([chatScript]), so intents only reduce [ChatContract.State] or emit the one-shot
 * [ChatContract.SideEffect.Dismiss] that asks the app-owned sheet to close. Dependency-free
 * (`@Inject constructor()`), as chat has no repository.
 *
 * Chat is a navigation leaf (rendered inside an app-owned sheet): it never navigates and
 * never references another feature. The `itemId` for a context-aware Split (§5 (b)) arrives
 * once via [ChatContract.Intent.Enter] (the overlay is not a NavDisplay entry, so there is
 * no SavedStateHandle to read it from) — [entered] guards against re-init on config change.
 *
 * The typing indicator → result transition is a short [viewModelScope] delay; the reveal is
 * guarded so a [ChatContract.Intent.Reset]/mode change during the delay cancels it cleanly.
 */
@HiltViewModel
internal class ChatViewModel @Inject constructor() :
    BaseViewModel<ChatContract.State, ChatContract.Intent, ChatContract.SideEffect>(ChatContract.State()) {

    /** One-time init guard: survives config changes (ViewModel instance persists). */
    private var entered = false

    override fun handleIntent(intent: ChatContract.Intent) {
        when (intent) {
            is ChatContract.Intent.Enter -> onEnter(intent.itemId)

            is ChatContract.Intent.SelectMode ->
                when (intent.mode) {
                    ChatMode.BrainDump, ChatMode.QuickAdd, ChatMode.WhatNow ->
                        updateState { ChatContract.State(mode = intent.mode) }
                    ChatMode.Split ->
                        updateState { ChatContract.State(mode = ChatMode.Split) } // picker (target null)
                    ChatMode.None ->
                        updateState { ChatContract.State() }
                }

            is ChatContract.Intent.Send -> onSend(intent.text)

            is ChatContract.Intent.PickSplitTarget ->
                updateState { copy(splitTarget = intent.title, fromContext = false) }

            is ChatContract.Intent.AnswerQuestion -> {
                updateState { copy(questionResolved = true, splitAnswer = intent.answer) }
                revealAfterThinking(ChatMode.Split)
            }

            ChatContract.Intent.SkipQuestion -> {
                updateState { copy(questionResolved = true, splitAnswer = null) }
                revealAfterThinking(ChatMode.Split)
            }

            is ChatContract.Intent.ToggleCard ->
                updateState { copy(uncheckedCardIds = uncheckedCardIds.toggle(intent.id)) }

            is ChatContract.Intent.ExcludeCard ->
                updateState { copy(excludedCardIds = excludedCardIds + intent.id) }

            ChatContract.Intent.RequestAnotherPick ->
                updateState { copy(cvRejectedFirst = true) }

            ChatContract.Intent.Reset ->
                updateState { ChatContract.State() }

            ChatContract.Intent.Commit,
            ChatContract.Intent.AcceptPick,
            ChatContract.Intent.Close ->
                setSideEffect(ChatContract.SideEffect.Dismiss)
        }
    }

    /** First-composition init. Context entry (§5 (b)) → Split with the target mounted. */
    private fun onEnter(itemId: String?) {
        if (entered) return
        entered = true
        if (itemId != null) {
            updateState {
                ChatContract.State(
                    mode = ChatMode.Split,
                    splitTarget = itemId,
                    fromContext = true,
                )
            }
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
                updateState { ChatContract.State(mode = ChatMode.BrainDump, userText = text) }
                revealAfterThinking(ChatMode.BrainDump)
            }
            mode == ChatMode.BrainDump && !alreadySubmitted -> {
                updateState { copy(userText = text) }
                revealAfterThinking(ChatMode.BrainDump)
            }
            mode == ChatMode.QuickAdd && !alreadySubmitted -> {
                updateState { copy(userText = text) }
                revealAfterThinking(ChatMode.QuickAdd)
            }
            mode == ChatMode.WhatNow && !alreadySubmitted -> {
                updateState { copy(userText = text) }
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
        updateState { copy(thinking = true, resultVisible = false) }
        viewModelScope.launch {
            delay(THINKING_MILLIS)
            if (currentState.mode == mode && currentState.thinking) {
                updateState { copy(thinking = false, resultVisible = true) }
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
