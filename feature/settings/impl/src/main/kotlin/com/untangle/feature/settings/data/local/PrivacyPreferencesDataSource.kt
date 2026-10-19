package com.untangle.feature.settings.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.untangle.core.datastore.KeyHandoff
import com.untangle.core.datastore.PreferencesStoreFactory
import com.untangle.core.datastore.SharedStore
import com.untangle.core.datastore.dataOrEmpty
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 계정이 아니라 이 기기 사용자의 선택이라 **아무것도 이 파일을 지우지 않는다**(로그아웃도, 계정 삭제도 —
 * `clear()`가 없는 이유). 재인증이 수집 거부를 조용히 되돌리면 안 되고, 계정 삭제가 기본값을 복구하면
 * "계정을 지워달라"가 곧 기록 재개가 된다.
 */
@Singleton
internal class PrivacyPreferencesDataSource(private val dataStore: DataStore<Preferences>) {

    @Inject
    constructor(factory: PreferencesStoreFactory) : this(
        factory.create(FILE, KeyHandoff(SharedStore.Settings, setOf(SESSION_RECORDING_ENABLED))),
    )

    /**
     * 화면 이용 기록(Clarity 세션 리플레이) 수집 여부. **기본 `true`** — 처리방침이 약속한 것은
     * 사전 동의가 아니라 거부권이라 수집이 기본이고 사용자가 끈다.
     *
     * 키 없음/읽기 [IOException] → `true`. 손상된 스토어는 "거부 기록이 없다"는 점에서 신규 설치와
     * 구분되지 않으므로, 여기서 `false`로 내려가면 알아채지 못하는 전면 수집 중단이 된다.
     */
    val sessionRecordingEnabled: Flow<Boolean> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[SESSION_RECORDING_ENABLED] ?: true }

    suspend fun setSessionRecordingEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[SESSION_RECORDING_ENABLED] = enabled }
    }

    private companion object {
        const val FILE = "untangle_privacy"
        val SESSION_RECORDING_ENABLED = booleanPreferencesKey("sessionRecordingEnabled")
    }
}
