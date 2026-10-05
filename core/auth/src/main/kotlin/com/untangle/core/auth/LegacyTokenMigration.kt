package com.untangle.core.auth

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import com.untangle.core.datastore.user.UserPreferencesDataSource

/**
 * 계정 파일(`untangle_user`)의 토큰을 이 파일로 옮긴다. DataStore가 [cleanUp]을 새 값이 기록된 뒤에만
 * 부르고, 초기화가 던지면 첫 방출 없이 다음 수집에서 다시 시도해 옛 키를 지우는 순서가 지켜진다.
 *
 * 옛 파일 읽기 에러를 잡지 않는다 — 옮길 토큰이 없다고 판정하면 새 계정이 발급되고, 다음 실행은
 * 새 파일에 세션이 있다며 옛 토큰을 버린다.
 */
internal class LegacyTokenMigration(
    private val legacy: UserPreferencesDataSource,
) : DataMigration<Preferences> {

    override suspend fun shouldMigrate(currentData: Preferences): Boolean = legacy.legacySession() != null

    // 새 파일에 세션이 있으면 덮지 않는다 — 복사 뒤 지우기 전에 죽은 재시도와, 이미 다른 세션이
    // 있는 경우 모두 옛 토큰을 버린다.
    override suspend fun migrate(currentData: Preferences): Preferences {
        if (currentData.toAuthTokens() != null) return currentData
        val old = legacy.legacySession() ?: return currentData
        return currentData.toMutablePreferences().apply {
            this[ACCESS_TOKEN] = old.accessToken
            this[REFRESH_TOKEN] = old.refreshToken
            old.userId?.let { this[USER_ID] = it }
        }.toPreferences()
    }

    override suspend fun cleanUp() {
        legacy.clearLegacySession()
    }
}
