package com.untangle.core.auth

import com.untangle.core.network.di.TokenProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 요청마다 읽히는 **동기** 스냅샷 — 영속 사본은 비동기 DataStore라 매 요청 DataStore를 기다릴 수
 * 없다. core:network의 [TokenProvider]를 **직접 구현**한다: 매 요청 [token]을 읽어 가는 것이 이
 * 캐시가 존재하는 이유라, 위임만 하는 어댑터를 하나 더 두면 같은 말을 두 번 하는 셈이다.
 *
 * 저장 사본과 이 스냅샷을 맞추는 일은 [TokenManager] 몫이다.
 */
@Singleton
internal class TokenMemoryCache @Inject constructor() : TokenProvider {

    private val ref = AtomicReference<AuthTokens?>(null)

    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _userId = MutableStateFlow<String?>(null)
    val userId: StateFlow<String?> = _userId.asStateFlow()

    private val _sessionInstanceId = MutableStateFlow<String?>(null)
    val sessionInstanceId: StateFlow<String?> = _sessionInstanceId.asStateFlow()

    /** null이면 그 요청은 미인증으로 나간다. */
    override fun token(): String? = ref.get()?.accessToken

    fun refreshToken(): String? = ref.get()?.refreshToken

    fun userId(): String? = ref.get()?.userId

    fun sessionInstanceId(): String? = ref.get()?.sessionInstanceId

    fun authenticatedSessionInstanceId(): String? =
        ref.get()?.let { tokens ->
            tokens.sessionInstanceId.takeIf { !tokens.refreshToken.isBlank() }
        }

    /**
     * 인증 여부의 기준은 access가 아니라 **refresh** 토큰이다 — access는 만료돼도 갱신되지만
     * refresh가 없으면 그 세션은 되살릴 수 없다.
     */
    fun set(tokens: AuthTokens?) {
        ref.set(tokens)
        _sessionInstanceId.value = tokens?.sessionInstanceId
        _userId.value = tokens?.userId
        _authState.value = if (!tokens?.refreshToken.isNullOrBlank()) {
            AuthState.Authenticated
        } else {
            AuthState.Unauthenticated
        }
    }
}
