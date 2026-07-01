package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Chat MVI ViewModel. Inherits the project's own [BaseViewModel] (core:common) — no
 * external MVI library, and no data layer: the conversation is a fixed mock script
 * (DESIGN-SPEC §3), so intents only reduce [ChatState] or emit the one-shot
 * [ChatSideEffect.Dismiss] that asks the app-owned sheet to close.
 *
 * Chat is a navigation leaf (rendered inside an app-owned sheet): it never navigates
 * and never references another feature.
 */
@HiltViewModel
internal class ChatViewModel @Inject constructor() :
    BaseViewModel<ChatState, ChatIntent, ChatSideEffect>(ChatState()) {

    override fun handleIntent(intent: ChatIntent) {
        when (intent) {
            is ChatIntent.PickTask ->
                updateState {
                    copy(currentFlow = intent.flow, splitAnswered = false, splitAnswer = null)
                }

            is ChatIntent.Send ->
                // Mock: typing from the idle picker kicks off a brain dump; otherwise inert.
                if (currentState.currentFlow == ChatFlow.None) {
                    updateState { copy(currentFlow = ChatFlow.Brain, userDump = intent.text) }
                }

            is ChatIntent.SplitAnswer ->
                updateState { copy(splitAnswered = true, splitAnswer = intent.answer) }

            ChatIntent.Soften ->
                updateState { copy(splitAnswered = false, splitAnswer = null) }

            ChatIntent.Reset ->
                updateState {
                    copy(
                        currentFlow = ChatFlow.None,
                        splitAnswered = false,
                        splitAnswer = null,
                        userDump = null,
                    )
                }

            ChatIntent.ApplySplit,
            ChatIntent.Apply,
            ChatIntent.Close ->
                setSideEffect(ChatSideEffect.Dismiss)
        }
    }
}
