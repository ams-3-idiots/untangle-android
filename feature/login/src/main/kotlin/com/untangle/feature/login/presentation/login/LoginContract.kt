package com.untangle.feature.login.presentation.login

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.login.domain.model.LoginFailureReason
import com.untangle.feature.login.domain.model.ProviderCredential

internal interface LoginContract {

    data class State(
        val isLoading: Boolean = false,
        val testLoginAvailable: Boolean = false,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {
        data class SubmitCredential(val credential: ProviderCredential) : Intent

        data class SignInFailed(
            val reason: LoginFailureReason,
            val message: UiText?,
        ) : Intent

        data object TestSignIn : Intent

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
