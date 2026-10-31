package com.untangle.core.datastore.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.untangle.core.datastore.dataOrEmpty
import com.untangle.core.datastore.di.SettingsDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 계정이 아니라 이 기기 사용자의 선택이라 **아무것도 이 스토어를 지우지 않는다**(로그아웃도, 계정
 * 삭제도 — `clear()`가 없는 이유). 쓰는 피처(settings)와 읽는 피처(notification)가 달라 여기 둔다.
 */
@Singleton
class SettingsPreferencesDataSource @Inject constructor(
    @SettingsDataStore private val dataStore: DataStore<Preferences>,
) {

    /**
     * 할 일 리마인더 사용 여부. **기본 `true`** — 시각을 정해 둔 할 일에 알림이 오지 않는데 원인이
     * 켠 적 없는 토글이면 사용자가 짐작할 방법이 없다. 키 없음/읽기 [IOException]도 같은 이유로 `true`.
     *
     * OS 권한과 별개 상태다: 꺼져 있으면 권한이 있어도 예약하지 않는다.
     */
    val reminderEnabled: Flow<Boolean> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[REMINDER_ENABLED] ?: true }

    suspend fun setReminderEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[REMINDER_ENABLED] = enabled
        }
    }

    /**
     * 광고성 정보 수신 동의. `null`은 아직 묻지 않음이다 — "다음에 할게요"는 `false`로 남겨 다시 묻지 않는다.
     * 읽기 실패도 `null`이라 동의로 읽히지 않는다.
     */
    val marketingConsent: Flow<Boolean?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[MARKETING_CONSENT] }

    suspend fun setMarketingConsent(consented: Boolean) {
        dataStore.edit { prefs ->
            prefs[MARKETING_CONSENT] = consented
        }
    }

    private companion object {
        val REMINDER_ENABLED = booleanPreferencesKey("reminderEnabled")
        val MARKETING_CONSENT = booleanPreferencesKey("marketingConsent")
    }
}
