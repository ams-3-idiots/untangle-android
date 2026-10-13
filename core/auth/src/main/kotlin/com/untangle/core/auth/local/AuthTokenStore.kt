package com.untangle.core.auth.local

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.auth.AuthTokens
import com.untangle.core.datastore.user.UserPreferencesDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.io.IOException

internal const val AUTH_FILE_NAME = "untangle_auth"
internal val ACCESS_TOKEN = stringPreferencesKey("accessToken")
internal val REFRESH_TOKEN = stringPreferencesKey("refreshToken")
internal val USER_ID = stringPreferencesKey("userId")
internal val SESSION_INSTANCE_ID = stringPreferencesKey("sessionInstanceId")

internal class AuthTokenStore(private val dataStore: DataStore<Preferences>) {

    val session: Flow<AuthTokens?> = dataStore.data.map { it.toAuthTokens() }

    // onlyIf는 변환 안에서 평가해야 끼어든 clear·새 쓰기를 옛 세션이 덮지 않는다.
    suspend fun write(tokens: AuthTokens, onlyIf: () -> Boolean = { true }) {
        dataStore.edit { prefs ->
            if (!onlyIf()) return@edit
            prefs[ACCESS_TOKEN] = tokens.accessToken
            prefs[REFRESH_TOKEN] = tokens.refreshToken
            val userId = tokens.userId
            if (userId == null) prefs.remove(USER_ID) else prefs[USER_ID] = userId
            val sessionInstanceId = tokens.sessionInstanceId
            if (sessionInstanceId == null) {
                prefs.remove(SESSION_INSTANCE_ID)
            } else {
                prefs[SESSION_INSTANCE_ID] = sessionInstanceId
            }
        }
    }

    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(ACCESS_TOKEN)
            prefs.remove(REFRESH_TOKEN)
            prefs.remove(USER_ID)
            prefs.remove(SESSION_INSTANCE_ID)
        }
    }
}

internal fun Preferences.toAuthTokens(): AuthTokens? {
    val access = this[ACCESS_TOKEN]
    val refresh = this[REFRESH_TOKEN]
    if (access.isNullOrBlank() || refresh.isNullOrBlank()) return null
    return AuthTokens(
        accessToken = access,
        refreshToken = refresh,
        userId = this[USER_ID],
        sessionInstanceId = this[SESSION_INSTANCE_ID],
    )
}

// 파싱 도중 스트림이 던진 I/O 에러도 손상으로 온다 — 비우지 않고 다시 던진다.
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
