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
 * user name (#129), the onboarding chat 진입 기록 (#131 · 의미 개정 #152) and the
 * Revisit last-shown day (#141).
 *
 * Reads expose a reactive [Flow], writes are `suspend` + atomic via `edit {}`.
 * Cross-feature by design — feature:login writes the name at onboarding and reads
 * the onboarding-chat flag (gate signal), while feature:chat reads the name
 * (greeting) and records the onboarding chat entry — hence core:datastore placement
 * (contract §3-A: only genuinely shared prefs live here). The Revisit marker is
 * written and read by feature:todo alone, but it shares this store's account
 * lifetime (it is cleared on logout together with the rest), so it lives here
 * rather than in a feature-owned store.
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
     * 온보딩 챗을 **한 번 열었는가** (#131 — 의미 개정 #152). feature:chat이 강제 온보딩 챗에
     * **진입하는 순간** `true`를 기록하고, feature:login의 게이트가 이 값을 읽어 시트를 강제할지
     * 정한다.
     *
     * "완주"가 아니라 "진입"이 기준인 이유(#152): 완료 조건(첫 쪼개기 저장)이 AI 호출에 걸려
     * 있어 호출이 계속 실패하면 dismiss 불가 시트에서 홈으로 갈 방법이 없었고, 앱을 강제 종료해도
     * 같은 시트가 다시 떠 락이 반복됐다. 강제는 **최초 1회 세션**으로 소진되고, 그 세션을 끝까지
     * 끌고 가는 것은 app의 시트 래치가 맡는다.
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
     * name, the onboarding chat 진입 기록 and the Revisit marker share the account's
     * lifetime, so a re-login re-onboards from scratch and re-evaluates Revisit.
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
