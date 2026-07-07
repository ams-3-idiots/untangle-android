package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Chat MVI ViewModel. Inherits the project's own [BaseViewModel] (core:common) — no
 * external MVI library, and no data layer: the conversation is a fixed mock script
 * (DESIGN-SPEC §3), so intents only reduce [ChatContract.State] or emit the one-shot
 * [ChatContract.SideEffect.Dismiss] that asks the app-owned sheet to close.
 *
 * Chat is a navigation leaf (rendered inside an app-owned sheet): it never navigates
 * and never references another feature.
 */
@HiltViewModel
internal class ChatViewModel @Inject constructor() :
    BaseViewModel<ChatContract.State, ChatContract.Intent, ChatContract.Event, ChatContract.SideEffect>(ChatContract.State()) {

    override fun handleIntent(intent: ChatContract.Intent) {
        when (intent) {
            is ChatContract.Intent.PickTask ->
                dispatch(ChatContract.Event.FlowPicked(intent.flow))

            is ChatContract.Intent.Send ->
                // Mock: typing from the idle picker kicks off a brain dump; otherwise inert.
                if (currentState.currentFlow == ChatFlow.None) {
                    dispatch(ChatContract.Event.BrainDumpStarted(intent.text))
                }

            is ChatContract.Intent.SplitAnswer ->
                dispatch(ChatContract.Event.SplitAnswered(intent.answer))

            ChatContract.Intent.Soften ->
                dispatch(ChatContract.Event.SplitSoftened)

            ChatContract.Intent.Reset ->
                dispatch(ChatContract.Event.FlowReset)

            ChatContract.Intent.ApplySplit,
            ChatContract.Intent.Apply,
            ChatContract.Intent.Close ->
                setSideEffect(ChatContract.SideEffect.Dismiss)
        }
    }

    override fun reduce(state: ChatContract.State, event: ChatContract.Event): ChatContract.State =
        when (event) {
            is ChatContract.Event.FlowPicked ->
                state.copy(currentFlow = event.flow, splitAnswered = false, splitAnswer = null)

            is ChatContract.Event.BrainDumpStarted ->
                state.copy(currentFlow = ChatFlow.Brain, userDump = event.text)

            is ChatContract.Event.SplitAnswered ->
                state.copy(splitAnswered = true, splitAnswer = event.answer)

            ChatContract.Event.SplitSoftened ->
                state.copy(splitAnswered = false, splitAnswer = null)

            ChatContract.Event.FlowReset ->
                state.copy(
                    currentFlow = ChatFlow.None,
                    splitAnswered = false,
                    splitAnswer = null,
                    userDump = null,
                )
        }
}
