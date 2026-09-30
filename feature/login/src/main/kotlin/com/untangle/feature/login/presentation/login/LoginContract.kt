package com.untangle.feature.login.presentation.login

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText

internal interface LoginContract {

    data class State(
        val isLoading: Boolean = false,
        val devSessionAvailable: Boolean = false,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {
        data object StartAsGuest : Intent
        data object StartAsDev : Intent
        data object TermsTapped : Intent
        data object PrivacyTapped : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data object LoginStarted : Event
        data object LoginFinished : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        data class ShowMessage(val message: UiText) : SideEffect
    }
}
