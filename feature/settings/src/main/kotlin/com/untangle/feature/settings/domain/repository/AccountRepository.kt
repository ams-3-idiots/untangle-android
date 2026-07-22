package com.untangle.feature.settings.domain.repository

/**
 * Domain contract for deleting the signed-in account (#150). The implementation
 * ([com.untangle.feature.settings.data.repository.AccountRepositoryImpl]) owns the remote call
 * *and* the local wipe that follows it, and translates every transport failure into a simple
 * success/failure outcome — no transport type (HttpResponseException / IOException) crosses this
 * boundary (ACL, contract §4-B).
 */
internal interface AccountRepository {

    /**
     * Deletes the account server-side, then — **only on success** — erases the on-device
     * footprint (local tasks, auth session, user prefs). Clearing the session is what returns
     * the app to the login gate, so a successful call ends with the user signed out.
     *
     * @return `true` when the server accepted the deletion and the local wipe ran, `false` on
     *   any failure (HTTP / offline / other). A failure leaves local data untouched — the
     *   account still exists server-side, so wiping the device would strand the user.
     */
    suspend fun deleteAccount(): Boolean
}
