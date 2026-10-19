package com.untangle.core.datastore.user

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.di.UserDataStore
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * `untangle_user`의 옛 세션 토큰 세 키. 계정 수명 피처 키는 각 피처가 자기 파일에 두고
 * [com.untangle.core.datastore.AccountScopedStore]로 등록한다.
 */
// TODO(#548): 옛 토큰 API·키는 core:auth 마이그레이션 전용 — 마이그레이션과 함께 지운다.
@Singleton
class UserPreferencesDataSource @Inject constructor(
    @UserDataStore private val dataStore: DataStore<Preferences>,
) {

    /** 읽기 [IOException]을 빈 값으로 접지 않고 던진다 — 접으면 마이그레이션이 옮길 토큰이 없다고 판정한다. */
    suspend fun legacySession(): StoredSession? = dataStore.data.first().toStoredSession()

    suspend fun clearLegacySession() {
        dataStore.edit { prefs ->
            prefs.remove(ACCESS_TOKEN)
            prefs.remove(REFRESH_TOKEN)
            prefs.remove(USER_ID)
        }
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
    }
}
