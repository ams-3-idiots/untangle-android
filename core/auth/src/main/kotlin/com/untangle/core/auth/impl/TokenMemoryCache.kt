package com.untangle.core.auth.impl

import com.untangle.core.auth.api.AuthState
import com.untangle.core.auth.api.AuthTokens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 요청마다 읽히는 **동기** 스냅샷 — 영속 사본은 비동기 DataStore라 매 요청 DataStore를 기다릴 수
 * 없다(core:network의 `TokenProvider`가 non-suspend인 이유). 콜드스타트에 [TokenManagerImpl]이
 * 저장 사본을 여기로 끌어올리고, 이후 두 사본을 맞추는 것도 그쪽 몫이다.
 */
@Singleton
internal class TokenMemoryCache @Inject constructor() {

    private val ref = AtomicReference<AuthTokens?>(null)

    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    fun accessToken(): String? = ref.get()?.accessToken

    fun refreshToken(): String? = ref.get()?.refreshToken

    fun userId(): String? = ref.get()?.userId

    /**
     * 인증 여부의 기준은 access가 아니라 **refresh** 토큰이다 — access는 만료돼도 갱신되지만
     * refresh가 없으면 그 세션은 되살릴 수 없다.
     */
    fun set(tokens: AuthTokens?) {
        ref.set(tokens)
        _authState.value = if (!tokens?.refreshToken.isNullOrBlank()) {
            AuthState.Authenticated
        } else {
            AuthState.Unauthenticated
        }
    }
}
