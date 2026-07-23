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
 * The **prefs datasource** for shared user preferences: the onboarding-captured user name, the
 * onboarding chat 진입 기록 and the Revisit last-shown day. Cross-feature by design —
 * feature:login writes the name and reads the onboarding-chat flag (gate signal), feature:chat
 * reads the name (greeting) and records the entry. The Revisit marker is feature:todo-only but
 * shares this store's account lifetime (cleared on logout together), so it lives here.
 */
@Singleton
class UserPreferencesDataSource @Inject constructor(
    @UserDataStore private val dataStore: DataStore<Preferences>,
) {

    /**
     * Emits the persisted user name, or `null` when unset/blank. A read [IOException]
     * degrades to `null` — consumers never crash on a corrupt store.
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
     * 온보딩 챗을 **한 번 열었는가** — "완주"가 아니라 "진입"이 기준이다. feature:chat이 강제
     * 온보딩 챗에 진입하는 순간 `true`를 기록하고, feature:login의 게이트가 읽어 시트 강제 여부를
     * 정한다. 완주를 기준으로 삼으면 완료 조건(AI 호출 성공)이 계속 실패할 때 dismiss 불가 시트에
     * 갇힌다 — 강제는 **최초 1회 세션**으로 소진되고, 그 세션을 끝까지 끌고 가는 것은 app의 시트
     * 래치 몫이다(근거 정본: core/datastore/CLAUDE.md).
     *
     * Missing key or a read [IOException] → `false`, so a fresh/corrupt store safely re-onboards.
     */
    val onboardingChatDone: Flow<Boolean> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs -> prefs[ONBOARDING_CHAT_DONE] ?: false }

    /** 온보딩 챗 진입을 기록한다 (`true` — 되돌리는 경로는 없고, 로그아웃 [clear]만 지운다). */
    suspend fun setOnboardingChatDone() {
        dataStore.edit { prefs ->
            prefs[ONBOARDING_CHAT_DONE] = true
        }
    }

    /**
     * The logical day (`'YYYY-MM-DD'`, 04:00 boundary) the Revisit screen was last shown for,
     * or `null` when it never has been. feature:todo compares it against today's key for the
     * once-a-day showing. Missing key or a read [IOException] → `null`, i.e. a fresh/corrupt
     * store errs toward showing Revisit rather than silently skipping it.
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
     * Removes all user prefs (alongside the session clear on logout) — the keys share the
     * account's lifetime, so a re-login re-onboards from scratch and re-evaluates Revisit.
     */
    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(USER_NAME)
            prefs.remove(ONBOARDING_CHAT_DONE)
            prefs.remove(LAST_REVISIT_DAY)
        }
    }

    private companion object {
        val USER_NAME = stringPreferencesKey("userName")
        val ONBOARDING_CHAT_DONE = booleanPreferencesKey("onboardingChatDone")
        val LAST_REVISIT_DAY = stringPreferencesKey("lastRevisitDay")
    }
}
