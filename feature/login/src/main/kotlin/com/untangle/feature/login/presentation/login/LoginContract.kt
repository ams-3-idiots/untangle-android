package com.untangle.feature.login.presentation.login

import com.untangle.core.common.base.BaseContract
import com.untangle.feature.login.domain.model.LoginFailureReason
import com.untangle.feature.login.domain.model.ProviderCredential

internal interface LoginContract {

    data class State(
        val isLoading: Boolean = false,
        /** 빌드 사실이라 seam에서 1회 시드된다(이벤트로 뒤집히지 않음). release에서는 항상 `false`. */
        val devLoginAvailable: Boolean = false,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {
        data class SubmitCredential(val credential: ProviderCredential) : Intent

        /** 서버 경로 밖(Credential Manager 단계) 실패라 분류를 호출부가 실어 보낸다. */
        data class SignInFailed(
            val reason: LoginFailureReason,
            val message: String?,
        ) : Intent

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
