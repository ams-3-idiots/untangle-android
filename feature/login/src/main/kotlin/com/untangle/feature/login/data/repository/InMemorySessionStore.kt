package com.untangle.feature.login.data.repository

import com.untangle.core.datastore.session.StoredSession
import com.untangle.feature.login.domain.model.LoginState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * non-suspend인 core:network `TokenProvider`가 요청마다 읽는 **동기** 스냅샷 — 영속 사본은 비동기
 * DataStore라 둘을 [SessionManager]가 메모리 먼저 맞춘다.
 */
@Singleton
internal class InMemorySessionStore @Inject constructor() {

    private val ref = AtomicReference<StoredSession?>(null)

    private val _loginState = MutableStateFlow<LoginState>(LoginState.Loading)
    val loginState: StateFlow<LoginState> = _loginState.asStateFlow()

    fun accessToken(): String? = ref.get()?.accessToken

    fun refreshToken(): String? = ref.get()?.refreshToken

    fun userId(): String? = ref.get()?.userId

    fun set(session: StoredSession?) {
        ref.set(session)
        _loginState.value = if (!session?.refreshToken.isNullOrBlank()) {
            LoginState.Authenticated
        } else {
            LoginState.Unauthenticated
        }
    }
}
