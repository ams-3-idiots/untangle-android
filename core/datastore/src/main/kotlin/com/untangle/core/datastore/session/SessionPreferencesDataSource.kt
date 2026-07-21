package com.untangle.core.datastore.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.di.SessionDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The **prefs datasource** for the persisted auth session (Google login).
 *
 * Reads expose a reactive [Flow] (offline-first: this is the single source of
 * truth for session presence), writes are `suspend` + atomic via `edit {}`. The
 * three keys are written/cleared together so a read never observes a half-written
 * session.
 *
 * This is a thin persistence seam only — it does **not** interpret the session
 * (freshness, refresh scheduling, "logged in" domain state). That belongs to
 * feature:login's session manager, which consumes this datasource (contract §3-A:
 * only genuinely shared session/auth prefs live in core:datastore).
 */
@Singleton
class SessionPreferencesDataSource @Inject constructor(
    @SessionDataStore private val dataStore: DataStore<Preferences>,
) {

    /**
     * Emits the persisted [StoredSession], or `null` when no usable session is
     * stored (either key absent/blank). A read [IOException] is swallowed to an
     * empty preferences read → `null`, so consumers never crash on a corrupt/
     * unreadable store — they simply observe "logged out".
     */
    val session: Flow<StoredSession?> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs ->
            val accessToken = prefs[ACCESS_TOKEN].orEmpty()
            val refreshToken = prefs[REFRESH_TOKEN].orEmpty()
            if (accessToken.isBlank() || refreshToken.isBlank()) {
                null
            } else {
                StoredSession(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAtEpochSec = prefs[EXPIRES_AT] ?: 0L,
                )
            }
        }

    /** Writes all three session keys atomically. */
    suspend fun update(session: StoredSession) {
        dataStore.edit { prefs ->
            prefs[ACCESS_TOKEN] = session.accessToken
            prefs[REFRESH_TOKEN] = session.refreshToken
            prefs[EXPIRES_AT] = session.expiresAtEpochSec
        }
    }

    /** Removes the auth keys (logout). */
    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(ACCESS_TOKEN)
            prefs.remove(REFRESH_TOKEN)
            prefs.remove(EXPIRES_AT)
        }
    }

    private companion object {
        val ACCESS_TOKEN = stringPreferencesKey("accessToken")
        val REFRESH_TOKEN = stringPreferencesKey("refreshToken")
        val EXPIRES_AT = longPreferencesKey("expiresAt")
    }
}
