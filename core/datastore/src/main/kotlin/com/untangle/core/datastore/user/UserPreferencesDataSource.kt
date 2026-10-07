package com.untangle.core.datastore.user

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.dataOrEmpty
import com.untangle.core.datastore.di.UserDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 계정 수명을 공유하는 키를 **한 파일**(`untangle_user`)에 모은다.
 * 기기 설정(`untangle_settings`)은 계정보다 오래 살아서 다른 파일이다.
 */
@Singleton
class UserPreferencesDataSource @Inject constructor(
    @UserDataStore private val dataStore: DataStore<Preferences>,
) {

    // TODO(#548): 옛 토큰 API·키는 core:auth 마이그레이션 전용 — 마이그레이션과 함께 지운다.
    /** 읽기 [IOException]을 빈 값으로 접지 않고 던진다 — 접으면 마이그레이션이 옮길 토큰이 없다고 판정한다. */
    suspend fun legacySession(): StoredSession? = dataStore.data.first().toStoredSession()

    suspend fun clearLegacySession() {
        dataStore.edit { prefs ->
            prefs.remove(ACCESS_TOKEN)
            prefs.remove(REFRESH_TOKEN)
            prefs.remove(USER_ID)
        }
    }

    /** 요청 시트를 마지막으로 띄운 논리적 날짜('YYYY-MM-DD'); null = 아직 띄운 적 없음. */
    val feedbackPromptDay: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[FEEDBACK_PROMPT_DAY] }
        .distinctUntilChanged()

    suspend fun setFeedbackPromptDay(day: String) {
        dataStore.edit { prefs ->
            prefs[FEEDBACK_PROMPT_DAY] = day
        }
    }

    /** 종결 마커 — 보냈거나, 두 번째 노출까지 지나갔으면 true. 이후 다시 청하지 않는다. */
    val feedbackPromptClosed: Flow<Boolean> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[FEEDBACK_PROMPT_CLOSED] ?: false }
        .distinctUntilChanged()

    suspend fun setFeedbackPromptClosed() {
        dataStore.edit { prefs ->
            prefs[FEEDBACK_PROMPT_CLOSED] = true
        }
    }

    val planAnytimeCollapsed: Flow<Boolean> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[PLAN_ANYTIME_COLLAPSED] ?: false }
        .distinctUntilChanged()

    suspend fun setPlanAnytimeCollapsed(collapsed: Boolean) {
        dataStore.edit { prefs ->
            prefs[PLAN_ANYTIME_COLLAPSED] = collapsed
        }
    }

    val todoDoneHidden: Flow<Boolean> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[TODO_DONE_HIDDEN] ?: false }
        .distinctUntilChanged()

    suspend fun setTodoDoneHidden(hidden: Boolean) {
        dataStore.edit { prefs ->
            prefs[TODO_DONE_HIDDEN] = hidden
        }
    }

    /**
     * 서버 동기화에 마지막으로 성공한 계정; null = 이 기기에서 아직 성공한 적 없음. 실행을 시작할
     * 때 현재 계정과 비교해 다르면 동기화 상태를 비운다.
     *
     * 앱 초기화가 지우지 않는다 — 초기화가 절반만 끝나 Room 행이 남았을 때 계정 불일치를 알아볼 근거다.
     */
    val lastSyncedAccountId: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[LAST_SYNCED_ACCOUNT_ID] }
        .distinctUntilChanged()

    /** 마지막으로 동기화에 성공한 시각(UTC ISO-8601 밀리초). 기록만 하고 실행 여부를 가르지 않는다. */
    val lastSyncSuccessAt: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[LAST_SYNC_SUCCESS_AT] }
        .distinctUntilChanged()

    /** 두 값을 한 번의 `edit`으로 쓴다 — 계정만 바뀌고 시각이 옛 값인 중간 상태를 만들지 않는다. */
    suspend fun markTaskSyncSuccess(accountId: String, at: String) {
        dataStore.edit { prefs ->
            prefs[LAST_SYNCED_ACCOUNT_ID] = accountId
            prefs[LAST_SYNC_SUCCESS_AT] = at
        }
    }

    suspend fun clearFeedbackPrompt() {
        dataStore.edit { prefs ->
            prefs.remove(FEEDBACK_PROMPT_DAY)
            prefs.remove(FEEDBACK_PROMPT_CLOSED)
        }
    }

    suspend fun clearPlanAnytimeCollapsed() {
        dataStore.edit { prefs -> prefs.remove(PLAN_ANYTIME_COLLAPSED) }
    }

    suspend fun clearTodoDoneHidden() {
        dataStore.edit { prefs -> prefs.remove(TODO_DONE_HIDDEN) }
    }

    private fun Preferences.toStoredSession(): StoredSession? {
        val accessToken = this[ACCESS_TOKEN].orEmpty()
        val refreshToken = this[REFRESH_TOKEN].orEmpty()
        return if (accessToken.isBlank() || refreshToken.isBlank()) {
            null
        } else {
            StoredSession(accessToken = accessToken, refreshToken = refreshToken, userId = this[USER_ID])
        }
    }

    private companion object {
        val ACCESS_TOKEN = stringPreferencesKey("accessToken")
        val REFRESH_TOKEN = stringPreferencesKey("refreshToken")
        val USER_ID = stringPreferencesKey("userId")
        val FEEDBACK_PROMPT_DAY = stringPreferencesKey("feedbackPromptDay")
        val FEEDBACK_PROMPT_CLOSED = booleanPreferencesKey("feedbackPromptClosed")
        val PLAN_ANYTIME_COLLAPSED = booleanPreferencesKey("planAnytimeCollapsed")
        val TODO_DONE_HIDDEN = booleanPreferencesKey("todoDoneHidden")
        val LAST_SYNCED_ACCOUNT_ID = stringPreferencesKey("lastSyncedAccountId")
        val LAST_SYNC_SUCCESS_AT = stringPreferencesKey("lastSyncSuccessAt")
    }
}
