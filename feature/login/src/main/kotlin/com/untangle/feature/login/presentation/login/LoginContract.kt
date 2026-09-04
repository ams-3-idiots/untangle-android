package com.untangle.feature.login.presentation.login

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText

internal interface LoginContract {

    data class State(
        val isLoading: Boolean = false,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {
        data object StartAsGuest : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data object LoginStarted : Event
        data object LoginFinished : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        data class ShowMessage(val message: UiText) : SideEffect
    }
}
