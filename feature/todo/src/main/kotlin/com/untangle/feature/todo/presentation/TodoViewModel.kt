package com.untangle.feature.todo.presentation

import com.untangle.core.common.mvi.MviViewModel
import com.untangle.core.navigation.InboxRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Todo MVI ViewModel. Inherits the project's own [MviViewModel] (core:common) — no
 * external MVI library.
 *
 * The loop is wired but behaviourless: intents reduce state or emit a one-shot
 * navigation effect. Real logic (via injected [com.untangle.feature.todo.domain]
 * use cases over core:data) lands with the product spec.
 */
@HiltViewModel
internal class TodoViewModel @Inject constructor(
    // private val todoUseCase: TodoUseCase,  // feature domain seam — injected when the spec lands
) : MviViewModel<TodoState, TodoIntent, TodoSideEffect>(TodoState()) {

    override fun handleIntent(intent: TodoIntent) {
        when (intent) {
            TodoIntent.Refresh ->
                setState { copy(isLoading = false) }

            TodoIntent.OpenInboxClicked ->
                sendEffect(TodoSideEffect.Navigate(InboxRoute))
        }
    }
}
