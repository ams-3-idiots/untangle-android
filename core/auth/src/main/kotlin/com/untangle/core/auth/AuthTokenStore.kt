package com.untangle.core.auth

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.user.UserPreferencesDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.io.IOException

// 파일·키 이름을 바꾸면 설치된 기기의 토큰이 사라져 그 게스트는 새 계정이 된다.
internal const val AUTH_FILE_NAME = "untangle_auth"
internal val ACCESS_TOKEN = stringPreferencesKey("accessToken")
internal val REFRESH_TOKEN = stringPreferencesKey("refreshToken")
internal val USER_ID = stringPreferencesKey("userId")

/** 읽기 에러를 빈 값으로 바꾸지 않는다 — 세션 없음으로 판정되면 게스트가 새로 발급된다. */
internal class AuthTokenStore(private val dataStore: DataStore<Preferences>) {

    val session: Flow<AuthTokens?> = dataStore.data.map { it.toAuthTokens() }

    suspend fun write(tokens: AuthTokens) {
        dataStore.edit { prefs ->
            prefs[ACCESS_TOKEN] = tokens.accessToken
            prefs[REFRESH_TOKEN] = tokens.refreshToken
            val userId = tokens.userId
            if (userId == null) prefs.remove(USER_ID) else prefs[USER_ID] = userId
        }
    }

    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(ACCESS_TOKEN)
            prefs.remove(REFRESH_TOKEN)
            prefs.remove(USER_ID)
        }
    }
}

internal fun Preferences.toAuthTokens(): AuthTokens? {
    val access = this[ACCESS_TOKEN]
    val refresh = this[REFRESH_TOKEN]
    if (access.isNullOrBlank() || refresh.isNullOrBlank()) return null
    return AuthTokens(accessToken = access, refreshToken = refresh, userId = this[USER_ID])
}

/**
 * 손상된 파일은 토큰을 되살릴 길이 없어 세션 없음으로 둔다. 없으면 모든 읽기·쓰기가 영구히 던진다.
 * 파싱 도중 스트림이 던진 I/O 에러도 손상으로 오므로 비우지 않고 다시 던진다.
 */
internal fun authCorruptionHandler() = ReplaceFileCorruptionHandler<Preferences> { e ->
    if (e.cause?.cause is IOException) throw e
    emptyPreferences()
}

internal fun authDataStore(
    legacy: UserPreferencesDataSource,
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    produceFile: () -> File,
): DataStore<Preferences> = PreferenceDataStoreFactory.create(
    corruptionHandler = authCorruptionHandler(),
    migrations = listOf(LegacyTokenMigration(legacy)),
    scope = scope,
    produceFile = produceFile,
)
