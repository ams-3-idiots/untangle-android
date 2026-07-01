package com.untangle.feature.todo.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract

/**
 * One-shot effects for the todo screen (navigation, toasts, ...). Collected once by
 * the Route. Stays `internal` (vertical slice).
 */
internal sealed interface TodoSideEffect : BaseContract.SideEffect {

    /**
     * Ask the host to navigate. Carries only a neutral core:navigation [NavKey] —
     * the feature never references another feature's types.
     */
    data class Navigate(val key: NavKey) : TodoSideEffect
}
