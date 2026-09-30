package com.untangle.feature.login.presentation.login

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText

internal interface LoginContract {

    companion object {
        const val LAST_PAGE = 2
    }

    data class State(
        val page: Int = 0,
        val isLoading: Boolean = false,
        val devSessionAvailable: Boolean = false,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {
        data object NextTapped : Intent
        data class PageSettled(val page: Int) : Intent
        data object StartAsGuest : Intent
        data object StartAsDev : Intent
        data object TermsTapped : Intent
        data object PrivacyTapped : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data class PageChanged(val page: Int) : Event
        data object LoginStarted : Event
        data object LoginFinished : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        data class ShowMessage(val message: UiText) : SideEffect
    }
}
