package com.untangle.feature.login.domain.model

/**
 * The auth gate signal — derived from stored-session presence by the session manager, never
 * persisted directly. [Loading] = 콜드 스타트 하이드레이션(스플래시).
 */
internal sealed interface LoginState {
    data object Loading : LoginState
    data object Unauthenticated : LoginState
    data object Authenticated : LoginState
}
