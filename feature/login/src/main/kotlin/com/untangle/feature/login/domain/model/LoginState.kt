package com.untangle.feature.login.domain.model

/**
 * The three states the auth gate renders from — the single signal that decides whether the
 * app content is shown at all. Owned by this feature's `domain/` (no shared domain bucket, #23).
 *
 * - [Loading]         : cold start, hydrating the persisted session (splash).
 * - [Unauthenticated] : no usable session — show the login screen (mandatory gate).
 * - [Authenticated]   : a session with a refresh token is present — show the app.
 *
 * Derived from [com.untangle.core.datastore.session.StoredSession] presence by the session
 * manager, never persisted directly.
 */
internal sealed interface LoginState {
    data object Loading : LoginState
    data object Unauthenticated : LoginState
    data object Authenticated : LoginState
}
