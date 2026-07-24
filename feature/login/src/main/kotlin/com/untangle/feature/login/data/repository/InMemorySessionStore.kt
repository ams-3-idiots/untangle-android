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
 * Synchronous in-memory session snapshot — what the (non-suspend) core:network `TokenProvider`
 * reads per request, plus the derived [loginState]. The persisted copy is async DataStore;
 * [SessionManager] syncs the two, memory first(로그인 직후 stale 토큰 읽기 방지).
 */
@Singleton
internal class InMemorySessionStore @Inject constructor() {

    private val ref = AtomicReference<StoredSession?>(null)

    private val _loginState = MutableStateFlow<LoginState>(LoginState.Loading)
    val loginState: StateFlow<LoginState> = _loginState.asStateFlow()

    fun accessToken(): String? = ref.get()?.accessToken

    fun refreshToken(): String? = ref.get()?.refreshToken

    fun set(session: StoredSession?) {
        ref.set(session)
        _loginState.value = if (!session?.refreshToken.isNullOrBlank()) {
            LoginState.Authenticated
        } else {
            LoginState.Unauthenticated
        }
    }
}
