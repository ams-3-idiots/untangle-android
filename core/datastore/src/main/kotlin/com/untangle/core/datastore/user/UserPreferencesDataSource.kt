package com.untangle.core.datastore.user

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.dataOrEmpty
import com.untangle.core.datastore.di.UserDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Revisit 마커는 feature:todo 전용이지만 이 스토어의 계정 수명(로그아웃 시 함께 clear)을 공유해
 * 여기 둔다.
 */
@Singleton
class UserPreferencesDataSource @Inject constructor(
    @UserDataStore private val dataStore: DataStore<Preferences>,
) {

    val userName: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[USER_NAME]?.takeIf { it.isNotBlank() } }

    suspend fun setUserName(name: String) {
        dataStore.edit { prefs ->
            prefs[USER_NAME] = name
        }
    }

    /**
     * 로그인 provider가 준 표시 이름 — 온보딩 이름 스텝의 **프리필 제안**이지 확정값이 아니다.
     * 확정값([userName])에 쓰면 게이트가 이름 스텝을 통째로 건너뛴다.
     */
    val suggestedName: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[SUGGESTED_NAME]?.takeIf { it.isNotBlank() } }

    /**
     * **로그인 경로는 이름이 없어도 항상 호출한다** — 안 쓰면 직전 계정의 제안이 남아 다른 사람
     * 이름이 프리필되는 창이 생긴다.
     */
    suspend fun setSuggestedName(name: String?) {
        val suggestion = name?.trim()?.takeIf { it.isNotBlank() }
        dataStore.edit { prefs ->
            if (suggestion == null) prefs.remove(SUGGESTED_NAME) else prefs[SUGGESTED_NAME] = suggestion
        }
    }

    /**
     * 온보딩 챗을 **한 번 열었는가** — 이름과 달리 "완주"가 아니라 "진입"이 기준이다. 완주를 기준으로
     * 삼으면 완료 조건(AI 호출 성공)이 계속 실패할 때 dismiss 불가 시트에 갇힌다. 강제는 **최초 1회
     * 세션**으로 소진되고, 그 세션을 끝까지 끄는 것은 app의 시트 래치 몫이다.
     *
     * 키 없음/읽기 [IOException] → `false`(새 스토어·손상 시 안전하게 재온보딩).
     */
    val onboardingChatDone: Flow<Boolean> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[ONBOARDING_CHAT_DONE] ?: false }

    /** 되돌리는 경로는 없고 로그아웃 [clear]만 지운다. */
    suspend fun setOnboardingChatDone() {
        dataStore.edit { prefs ->
            prefs[ONBOARDING_CHAT_DONE] = true
        }
    }

    /**
     * Revisit 화면을 마지막으로 보여준 논리적 날짜(`'YYYY-MM-DD'`, 04:00 경계). 키 없음/읽기
     * [IOException] → `null`, 즉 조용히 건너뛰는 쪽이 아니라 **표시하는 쪽**으로 degrade 한다.
     */
    val lastRevisitDay: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[LAST_REVISIT_DAY] }

    suspend fun setLastRevisitDay(day: String) {
        dataStore.edit { prefs ->
            prefs[LAST_REVISIT_DAY] = day
        }
    }

    /** 키들이 계정 수명을 공유한다 — 재로그인은 재온보딩 + Revisit 재판정이다. */
    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(USER_NAME)
            prefs.remove(SUGGESTED_NAME)
            prefs.remove(ONBOARDING_CHAT_DONE)
            prefs.remove(LAST_REVISIT_DAY)
        }
    }

    private companion object {
        val USER_NAME = stringPreferencesKey("userName")
        val SUGGESTED_NAME = stringPreferencesKey("suggestedName")
        val ONBOARDING_CHAT_DONE = booleanPreferencesKey("onboardingChatDone")
        val LAST_REVISIT_DAY = stringPreferencesKey("lastRevisitDay")
    }
}
