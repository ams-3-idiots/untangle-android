package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Chat MVI ViewModel. Inherits the project's own [BaseViewModel] (core:common) — no
 * external MVI library. Any AI / remote work also flows through core:data (behind
 * this feature's `data/` layer), never core:network directly.
 *
 * Chat is a navigation leaf (rendered inside an app-owned sheet): it does not
 * navigate. The loop is wired but behaviourless — intents reduce state or emit the
 * one-shot Dismiss effect. Real logic lands with the product spec.
 */
@HiltViewModel
internal class ChatViewModel @Inject constructor(
    // private val chatUseCase: ChatUseCase,  // feature domain seam — injected when the spec lands
) : BaseViewModel<ChatState, ChatIntent, ChatSideEffect>(ChatState()) {

    override fun handleIntent(intent: ChatIntent) {
        when (intent) {
            ChatIntent.Refresh ->
                updateState { copy(isLoading = false) }

            ChatIntent.CloseClicked ->
                setSideEffect(ChatSideEffect.Dismiss)
        }
    }
}
