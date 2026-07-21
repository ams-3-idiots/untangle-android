package com.untangle.core.datastore.user

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.di.UserDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The **prefs datasource** for shared user preferences: the onboarding-captured
 * user name (#129).
 *
 * Reads expose a reactive [Flow], writes are `suspend` + atomic via `edit {}`.
 * Cross-feature by design — feature:login writes the name at onboarding while
 * feature:chat reads it (greeting) — hence core:datastore placement
 * (contract §3-A: only genuinely shared prefs live here).
 */
@Singleton
class UserPreferencesDataSource @Inject constructor(
    @UserDataStore private val dataStore: DataStore<Preferences>,
) {

    /**
     * Emits the persisted user name, or `null` when unset/blank. A read
     * [IOException] is swallowed to an empty preferences read → `null`, so
     * consumers never crash on a corrupt/unreadable store.
     */
    val userName: Flow<String?> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs -> prefs[USER_NAME]?.takeIf { it.isNotBlank() } }

    /** Persists the user name. */
    suspend fun setUserName(name: String) {
        dataStore.edit { prefs ->
            prefs[USER_NAME] = name
        }
    }

    /** Removes the stored name (called alongside the session clear on logout). */
    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(USER_NAME)
        }
    }

    private companion object {
        val USER_NAME = stringPreferencesKey("userName")
    }
}
