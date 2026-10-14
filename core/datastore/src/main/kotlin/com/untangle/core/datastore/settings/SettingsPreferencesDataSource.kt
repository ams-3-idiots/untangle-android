package com.untangle.core.datastore.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.untangle.core.datastore.dataOrEmpty
import com.untangle.core.datastore.di.SettingsDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 계정이 아니라 이 기기 사용자의 선택이라 **아무것도 이 스토어를 지우지 않는다**(로그아웃도, 계정
 * 삭제도 — `clear()`가 없는 이유). 재인증이 수집 거부를 조용히 되돌리면 안 되고, 계정 삭제가
 * 기본값을 복구하면 "계정을 지워달라"가 곧 기록 재개가 된다.
 */
@Singleton
class SettingsPreferencesDataSource @Inject constructor(
    @SettingsDataStore private val dataStore: DataStore<Preferences>,
) {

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
        dataStore.edit { prefs ->
            prefs[SESSION_RECORDING_ENABLED] = enabled
        }
    }

    /**
     * 권한 대화상자를 띄운 누적 횟수. 기본 `0`. 진입점(홈 도착 자동 요청·설정 토글)을 구분하지 않는다 —
     * Android 13 이상은 두 번 거절하면 OS가 대화상자를 더 띄우지 않으므로, 여기서 센 횟수가 실제로 뜬
     * 횟수와 어긋나지 않는다. 허용 여부는 여기 없다(정본은 시스템이다).
     *
     * 기존 boolean 마커에서 값을 승계하지 않는다 — 최악이 카운터 `0`에서 다시 시작해 최대 두 번 더
     * 묻는 것이라, 이 기기 마커 하나에 마이그레이션을 붙이는 값이 없다.
     */
    val notificationPermissionRequestCount: Flow<Int> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[NOTIFICATION_PERMISSION_REQUEST_COUNT] ?: 0 }

    suspend fun tryIncrementNotificationPermissionRequestCount(maxRequests: Int): Boolean {
        var incremented = false
        dataStore.edit { prefs ->
            val count = prefs[NOTIFICATION_PERMISSION_REQUEST_COUNT] ?: 0
            if (count < maxRequests) {
                prefs[NOTIFICATION_PERMISSION_REQUEST_COUNT] = count + 1
                incremented = true
            }
        }
        return incremented
    }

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

    private companion object {
        val SESSION_RECORDING_ENABLED = booleanPreferencesKey("sessionRecordingEnabled")
        val NOTIFICATION_PERMISSION_REQUEST_COUNT = intPreferencesKey("notificationPermissionRequestCount")
        val REMINDER_ENABLED = booleanPreferencesKey("reminderEnabled")
    }
}
