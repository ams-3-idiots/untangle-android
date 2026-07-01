package com.untangle.feature.todo.presentation

import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.navigation.ChatRoute
import com.untangle.core.navigation.InboxRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Todo (home) MVI ViewModel. Inherits the project's own [BaseViewModel] (core:common)
 * — no external MVI library.
 *
 * The loop is wired but behaviourless: intents reduce state or emit a one-shot
 * navigation effect carrying a neutral core:navigation [NavKey]. The host decides
 * how to honour it (back-stack push for [InboxRoute], overlay sheet for [ChatRoute]).
 * Real logic (via injected [com.untangle.feature.todo.domain] use cases over
 * core:data) lands with the product spec.
 */
@HiltViewModel
internal class TodoViewModel @Inject constructor(
    // private val todoUseCase: TodoUseCase,  // feature domain seam — injected when the spec lands
) : BaseViewModel<TodoState, TodoIntent, TodoSideEffect>(TodoState()) {

    override fun handleIntent(intent: TodoIntent) {
        when (intent) {
            TodoIntent.Refresh ->
                updateState { copy(isLoading = false) }

            TodoIntent.OpenInboxClicked ->
                setSideEffect(TodoSideEffect.Navigate(InboxRoute))

            TodoIntent.OpenChatClicked ->
                setSideEffect(TodoSideEffect.Navigate(ChatRoute()))
        }
    }
}
