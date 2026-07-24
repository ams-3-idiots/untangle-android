package com.untangle.feature.settings.domain.repository

internal interface AccountRepository {

    /**
     * Deletes the account server-side, then **only on success** erases the on-device footprint
     * (the session clear is what returns the app to the login gate). `false` = any failure,
     * local data untouched — the account still exists server-side. Transport types stay inside.
     */
    suspend fun deleteAccount(): Boolean
}
