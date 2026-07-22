package com.untangle.core.datastore.user

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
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
 * user name (#129), the onboarding chat progress (#131) and the Revisit
 * last-shown day (#141).
 *
 * Reads expose a reactive [Flow], writes are `suspend` + atomic via `edit {}`.
 * Cross-feature by design — feature:login writes the name at onboarding and reads
 * the onboarding-chat-done flag (gate signal), while feature:chat reads the name
 * (greeting) and writes/reads the onboarding chat progress (save/complete, resume)
 * — hence core:datastore placement (contract §3-A: only genuinely shared prefs
 * live here). The Revisit marker is written and read by feature:todo alone, but it
 * shares this store's account lifetime (it is cleared on logout together with the
 * rest), so it lives here rather than in a feature-owned store.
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

    /**
     * Whether the forced onboarding chat has been completed (#131) — feature:chat
     * writes `true` when the first split step is saved; feature:login's gate reads
     * it to keep the onboarding chat sheet pending. Missing key or a read
     * [IOException] → `false`, so a fresh/corrupt store safely re-onboards.
     */
    val onboardingChatDone: Flow<Boolean> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs -> prefs[ONBOARDING_CHAT_DONE] ?: false }

    /** Persists onboarding chat completion (`true` — there is no un-complete path). */
    suspend fun setOnboardingChatDone() {
        dataStore.edit { prefs ->
            prefs[ONBOARDING_CHAT_DONE] = true
        }
    }

    /**
     * Task ids saved from the onboarding brain-dump, **in selection order** (#131).
     * `done == false && ids != empty` marks the intermediate stage: on relaunch the
     * onboarding chat resumes from the split question instead of restarting.
     *
     * Stored as a single comma-joined string rather than a `Set` key because a
     * `stringSetPreferencesKey` would lose the save order (ids are UUIDs, so they
     * never contain commas). Missing key or empty string → [emptyList]; a read
     * [IOException] is swallowed the same way as [userName].
     *
     * Written by feature:chat (onboarding save), read by feature:chat (resume).
     */
    val onboardingSavedTaskIds: Flow<List<String>> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs ->
            prefs[ONBOARDING_SAVED_TASK_IDS]
                ?.takeIf { it.isNotEmpty() }
                ?.split(',')
                ?: emptyList()
        }

    /** Persists the onboarding-saved task ids (comma-joined — order preserved). */
    suspend fun setOnboardingSavedTaskIds(ids: List<String>) {
        dataStore.edit { prefs ->
            prefs[ONBOARDING_SAVED_TASK_IDS] = ids.joinToString(separator = ",")
        }
    }

    /** Drops the intermediate stage marker (onboarding chat completed or restarted). */
    suspend fun clearOnboardingSavedTaskIds() {
        dataStore.edit { prefs ->
            prefs.remove(ONBOARDING_SAVED_TASK_IDS)
        }
    }

    /**
     * The logical day (`'YYYY-MM-DD'`, 04:00 boundary) the Revisit screen was last
     * shown for, or `null` when it never has been (#141). feature:todo compares it
     * against today's key to decide the once-a-day showing: equal → already seen
     * today, different (or null) → the day rolled over, show it.
     *
     * Missing key or a read [IOException] → `null`, i.e. a fresh/corrupt store errs
     * toward showing Revisit rather than silently skipping it.
     */
    val lastRevisitDay: Flow<String?> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs -> prefs[LAST_REVISIT_DAY] }

    /** Records the logical day Revisit was shown for (today's key). */
    suspend fun setLastRevisitDay(day: String) {
        dataStore.edit { prefs ->
            prefs[LAST_REVISIT_DAY] = day
        }
    }

    /**
     * Removes all user prefs (called alongside the session clear on logout) — the
     * name, the onboarding chat progress and the Revisit marker share the account's
     * lifetime, so a re-login re-onboards from scratch and re-evaluates Revisit.
     */
    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(USER_NAME)
            prefs.remove(ONBOARDING_CHAT_DONE)
            prefs.remove(ONBOARDING_SAVED_TASK_IDS)
            prefs.remove(LAST_REVISIT_DAY)
        }
    }

    private companion object {
        val USER_NAME = stringPreferencesKey("userName")
        val ONBOARDING_CHAT_DONE = booleanPreferencesKey("onboardingChatDone")
        val ONBOARDING_SAVED_TASK_IDS = stringPreferencesKey("onboardingSavedTaskIds")
        val LAST_REVISIT_DAY = stringPreferencesKey("lastRevisitDay")
    }
}
