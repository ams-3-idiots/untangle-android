package com.untangle.feature.chat.presentation

import com.untangle.core.common.mvi.MviViewModel
import com.untangle.core.navigation.TodoRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Chat MVI ViewModel. Inherits the project's own [MviViewModel] (core:common) — no
 * external MVI library. Any AI / remote work also flows through core:data (behind
 * this feature's `data/` layer), never core:network directly.
 *
 * The loop is wired but behaviourless: intents reduce state or emit a one-shot
 * navigation effect. Real logic lands with the product spec.
 */
@HiltViewModel
internal class ChatViewModel @Inject constructor(
    // private val chatUseCase: ChatUseCase,  // feature domain seam — injected when the spec lands
) : MviViewModel<ChatState, ChatIntent, ChatSideEffect>(ChatState()) {

    override fun handleIntent(intent: ChatIntent) {
        when (intent) {
            ChatIntent.Refresh ->
                setState { copy(isLoading = false) }

            ChatIntent.OpenTodoClicked ->
                sendEffect(ChatSideEffect.Navigate(TodoRoute))
        }
    }
}
