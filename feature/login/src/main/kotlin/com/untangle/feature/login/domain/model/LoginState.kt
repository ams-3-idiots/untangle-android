package com.untangle.feature.login.domain.model

/** 저장된 세션 유무에서 파생될 뿐 직접 영속되지 않는다. [Loading] = 콜드스타트 하이드레이션 중. */
internal sealed interface LoginState {
    data object Loading : LoginState
    data object Unauthenticated : LoginState
    data object Authenticated : LoginState
}
