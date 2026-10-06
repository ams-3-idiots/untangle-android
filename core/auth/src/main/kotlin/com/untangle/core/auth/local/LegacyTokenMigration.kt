package com.untangle.core.auth.local

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import com.untangle.core.auth.AuthTokens
import com.untangle.core.datastore.user.UserPreferencesDataSource
import java.io.IOException

internal class LegacyTokenMigration(
    private val legacy: UserPreferencesDataSource,
) : DataMigration<Preferences> {

    // 세션이 있으면 옛 파일 읽기 에러가 그 세션을 막지 않는다 — 옛 키 정리는 다음 실행으로 미룬다.
    override suspend fun shouldMigrate(currentData: Preferences): Boolean {
        if (currentData.toAuthTokens() == null) return legacy.legacySession() != null
        return try {
            legacy.legacySession() != null
        } catch (e: IOException) {
            false
        }
    }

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
