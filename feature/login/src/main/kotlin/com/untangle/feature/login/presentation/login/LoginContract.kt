package com.untangle.feature.login.presentation.login

import com.untangle.core.common.base.BaseContract

/**
 * Login MVI contract. A successful login flips the **global** auth state → the gate swaps to app
 * content, so there is no navigation effect here — only [State.isLoading] and a failure snackbar.
 */
internal interface LoginContract {

    data class State(
        val isLoading: Boolean = false,
        /** Build fact, seeded once from the seam (no event flips it). Always `false` in release. */
        val devLoginAvailable: Boolean = false,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {
        data class SubmitIdToken(val idToken: String) : Intent

        data class SignInFailed(val message: String?) : Intent

        data object DevSignIn : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data object LoginStarted : Event
        data object LoginFinished : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        data class ShowMessage(val message: String) : SideEffect
    }
}
