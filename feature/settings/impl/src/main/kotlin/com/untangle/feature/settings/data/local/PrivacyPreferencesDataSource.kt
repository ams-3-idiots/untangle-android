package com.untangle.feature.settings.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.preferencesOf
import com.untangle.core.datastore.KeyHandoff
import com.untangle.core.datastore.PreferencesStoreFactory
import com.untangle.core.datastore.SharedStore
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen

/**
 * 계정이 아니라 이 기기 사용자의 선택이라 **아무것도 이 파일을 지우지 않는다**(로그아웃도, 계정 삭제도 —
 * `clear()`가 없는 이유). 재인증이 수집 거부를 조용히 되돌리면 안 되고, 계정 삭제가 기본값을 복구하면
 * "계정을 지워달라"가 곧 기록 재개가 된다.
 */
@Singleton
internal class PrivacyPreferencesDataSource(private val dataStore: DataStore<Preferences>) {

    @Inject
    constructor(factory: PreferencesStoreFactory) : this(
        factory.create(
            FILE,
            KeyHandoff(SharedStore.Settings, setOf(SESSION_RECORDING_ENABLED)),
            corruptionReplacement = preferencesOf(SESSION_RECORDING_ENABLED to false),
        ),
    )

    // 읽을 수 없는 선택은 수집 거부로 취급하고, 읽기가 회복되면 저장된 선택을 다시 따른다.
    val sessionRecordingEnabled: Flow<Boolean> = dataStore.data
        .map { prefs -> prefs[SESSION_RECORDING_ENABLED] ?: true }
        .retryWhen { error, _ ->
            if (error is IOException) {
                emit(false)
                delay(500)
                true
            } else {
                false
            }
        }

    suspend fun setSessionRecordingEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[SESSION_RECORDING_ENABLED] = enabled }
    }

    private companion object {
        const val FILE = "untangle_privacy"
        val SESSION_RECORDING_ENABLED = booleanPreferencesKey("sessionRecordingEnabled")
    }
}
