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
 * In-memory mirror of the current session — the synchronous snapshot the (non-suspend)
 * [com.untangle.core.network.TokenProvider] reads on every request, plus the derived
 * [loginState] the gate observes. The persisted copy lives in
 * [com.untangle.core.datastore.session.SessionPreferencesDataSource]; [SessionManager] keeps the
 * two in sync (memory written first so a request never reads a stale token after login).
 *
 * `@Singleton` so the token provider, the manager and the gate all share one instance.
 */
@Singleton
internal class InMemorySessionStore @Inject constructor() {

    private val ref = AtomicReference<StoredSession?>(null)

    private val _loginState = MutableStateFlow<LoginState>(LoginState.Loading)
    val loginState: StateFlow<LoginState> = _loginState.asStateFlow()

    /** Current access token, or null when logged out (read synchronously by the auth interceptor). */
    fun accessToken(): String? = ref.get()?.accessToken

    /** Current refresh token, or null when logged out. */
    fun refreshToken(): String? = ref.get()?.refreshToken

    /**
     * Replaces the in-memory session and recomputes [loginState]: a session with a non-blank
     * refresh token → [LoginState.Authenticated], anything else (null / blank) → [Unauthenticated].
     */
    fun set(session: StoredSession?) {
        ref.set(session)
        _loginState.value = if (!session?.refreshToken.isNullOrBlank()) {
            LoginState.Authenticated
        } else {
            LoginState.Unauthenticated
        }
    }
}
