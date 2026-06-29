package com.untangle.feature.chat.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.mvi.UiEffect

/**
 * One-shot effects for the chat screen (navigation, toasts, ...). Collected once by
 * the Route. Stays `internal` (vertical slice).
 */
internal sealed interface ChatSideEffect : UiEffect {

    /**
     * Ask the host to navigate. Carries only a neutral core:navigation [NavKey] —
     * the feature never references another feature's types.
     */
    data class Navigate(val key: NavKey) : ChatSideEffect
}
