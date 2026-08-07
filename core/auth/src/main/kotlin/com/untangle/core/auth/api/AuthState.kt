package com.untangle.core.auth.api

/** [Loading]은 "아직 모른다"다 — 콜드스타트 하이드레이션이 끝나기 전 로그인 화면을 띄우지 않는다. */
sealed interface AuthState {
    data object Loading : AuthState
    data object Unauthenticated : AuthState
    data object Authenticated : AuthState
}
