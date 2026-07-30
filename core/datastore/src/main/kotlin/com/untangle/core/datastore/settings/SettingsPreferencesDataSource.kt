package com.untangle.core.datastore.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.untangle.core.datastore.di.SettingsDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The **prefs datasource** for device-scoped app settings — choices that belong to this install
 * rather than to the signed-in account, so **nothing clears this store**: not logout, not account
 * deletion. Re-authenticating must never silently undo a collection refusal, and account deletion
 * restoring the default would mean "delete my account" re-enables recording.
 */
@Singleton
class SettingsPreferencesDataSource @Inject constructor(
    @SettingsDataStore private val dataStore: DataStore<Preferences>,
) {

    /**
     * 화면 이용 기록(Microsoft Clarity 세션 리플레이) 수집 여부. **기본 `true`** — 처리방침이
     * 약속한 것은 사전 동의가 아니라 거부권이라 수집이 기본이고 사용자가 끈다.
     *
     * 키가 없거나 읽기 [IOException]이면 기본값(`true`)이다. 손상된 스토어는 신규 설치와
     * 구분되지 않으므로("거부 기록이 없다"), 여기서 `false`로 내려가면 알아채지 못하는 전면
     * 수집 중단이 된다. 반대로 **읽지 못한 것과 읽어서 없는 것을 구분해야 하는 지점**은
     * 초기화 직전의 동기 조회이며, 그 판단은 core:analytics 쪽이 소유한다.
     */
    val sessionRecordingEnabled: Flow<Boolean> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs -> prefs[SESSION_RECORDING_ENABLED] ?: true }

    suspend fun setSessionRecordingEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[SESSION_RECORDING_ENABLED] = enabled
        }
    }

    private companion object {
        val SESSION_RECORDING_ENABLED = booleanPreferencesKey("sessionRecordingEnabled")
    }
}
