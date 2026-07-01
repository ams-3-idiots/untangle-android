package com.untangle.feature.inbox.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract

/**
 * One-shot effects for the inbox screen (navigation, toasts, ...). Collected once
 * by the Route. Stays `internal` (vertical slice).
 */
internal sealed interface InboxSideEffect : BaseContract.SideEffect {

    /**
     * Ask the host to navigate. Carries only a neutral core:navigation [NavKey] —
     * the feature never references another feature's types, keeping navigation
     * hoisted and the slice isolated.
     */
    data class Navigate(val key: NavKey) : InboxSideEffect
}
