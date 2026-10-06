package com.untangle.core.auth

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import com.untangle.core.datastore.user.UserPreferencesDataSource

/**
 * 옛 파일 읽기 에러를 잡지 않는다 — 옮길 토큰이 없다고 판정하면 새 계정이 발급되고, 다음 실행은
 * 새 파일에 세션이 있다며 옛 토큰을 버린다.
 */
internal class LegacyTokenMigration(
    private val legacy: UserPreferencesDataSource,
) : DataMigration<Preferences> {

    override suspend fun shouldMigrate(currentData: Preferences): Boolean = legacy.legacySession() != null

    // 새 파일에 세션이 있으면 덮지 않고 옛 토큰만 지운다 — 복사 뒤 지우기 전에 죽은 재시도와,
    // 이미 다른 세션이 있는 경우 둘 다 그렇다.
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
