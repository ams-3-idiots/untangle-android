package com.untangle.feature.login.presentation.login

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.login.domain.model.LoginFailureReason
import com.untangle.feature.login.domain.model.ProviderCredential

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
        data class SubmitCredential(val credential: ProviderCredential) : Intent

        /**
         * Credential Manager 단계 실패 — 서버 경로가 아니라 분류를 호출부가 실어 보낸다.
         * [message]가 없으면(플랫폼 예외에 메시지 부재) ViewModel이 폴백 문구를 붙인다.
         */
        data class SignInFailed(
            val reason: LoginFailureReason,
            val message: UiText?,
        ) : Intent

        data object DevSignIn : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data object LoginStarted : Event
        data object LoginFinished : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        data class ShowMessage(val message: UiText) : SideEffect
    }
}
