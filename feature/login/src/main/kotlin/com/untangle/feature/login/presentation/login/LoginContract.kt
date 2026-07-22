package com.untangle.feature.login.presentation.login

import com.untangle.core.common.base.BaseContract

/**
 * MVI contract for the login screen — State / Intent / reducer Event / one-shot SideEffect unified
 * in one file (TEA-246). Stays `internal`; only [com.untangle.feature.login.LoginGate] is public.
 *
 * The successful login itself flips the **global** auth state (via the repository) → the gate
 * swaps to app content, so there is no navigation effect here — only [State.isLoading] (button
 * spinner) and a snackbar [SideEffect.ShowMessage] for failures.
 */
internal interface LoginContract {

    data class State(
        val isLoading: Boolean = false,
        /**
         * Whether the debug dev sign-in entry point exists in this build — set once from the
         * seam when the ViewModel is created (no event flips it). Always `false` in release, so
         * the button is never rendered there.
         */
        val devLoginAvailable: Boolean = false,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {
        /** A Google idToken was obtained from Credential Manager — exchange it at the backend. */
        data class SubmitIdToken(val idToken: String) : Intent

        /** The Credential Manager flow failed or was cancelled (message = its cause). */
        data class SignInFailed(val message: String?) : Intent

        /** "개발 계정으로 로그인" tapped (debug only — see [State.devLoginAvailable]). */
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
