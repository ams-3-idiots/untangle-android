package com.untangle.feature.inbox.presentation

import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.navigation.ChatRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Inbox MVI ViewModel. Inherits the project's own [BaseViewModel] (core:common) —
 * no external MVI library. The base owns `uiState`/`sideEffect`/`updateState`/
 * `setSideEffect`; this class only implements [handleIntent].
 *
 * The loop is wired but behaviourless: intents reduce state or emit a one-shot
 * navigation effect. Real logic (via injected [com.untangle.feature.inbox.domain]
 * use cases over core:data) lands with the product spec.
 */
@HiltViewModel
internal class InboxViewModel @Inject constructor(
    // private val inboxUseCase: InboxUseCase,  // feature domain seam — injected when the spec lands
) : BaseViewModel<InboxState, InboxIntent, InboxSideEffect>(InboxState()) {

    override fun handleIntent(intent: InboxIntent) {
        when (intent) {
            InboxIntent.Refresh ->
                updateState { copy(isLoading = false) }

            InboxIntent.OpenChatClicked ->
                setSideEffect(InboxSideEffect.Navigate(ChatRoute()))
        }
    }
}
