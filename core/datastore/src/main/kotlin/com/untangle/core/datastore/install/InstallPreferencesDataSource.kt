package com.untangle.core.datastore.install

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.untangle.core.datastore.dataOrEmpty
import com.untangle.core.datastore.di.InstallDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** [captured]가 서면 다시 묻지 않는다. [attempts]는 일시 실패 횟수 — 상한 판정은 호출자가 한다. */
data class EntryPointCapture(val captured: Boolean, val attempts: Int)

/**
 * 설치 단위 마커. 계정·설정과 파일이 다른 이유는 수명이다 — 유입 경로는 재설치 전까지 바뀌지 않으므로
 * 로그아웃·계정 삭제 어느 경로도 지우지 않는다(`clear()`가 없다).
 */
@Singleton
class InstallPreferencesDataSource @Inject constructor(
    @InstallDataStore private val dataStore: DataStore<Preferences>,
) {

    /**
     * 키 없음/읽기 IOException → `captured=false, attempts=0`. 손상된 스토어에서 `true`로 강등하면 그
     * 설치는 영영 계측되지 않는데, `false`는 같은 값을 한 번 더 세팅할 뿐이다(referrer는 90일간 불변).
     */
    val entryPointCapture: Flow<EntryPointCapture> = dataStore.dataOrEmpty().map { prefs ->
        EntryPointCapture(
            captured = prefs[ENTRY_POINT_CAPTURED] ?: false,
            attempts = prefs[ENTRY_POINT_ATTEMPTS] ?: 0,
        )
    }

    suspend fun markEntryPointCaptured() {
        dataStore.edit { prefs -> prefs[ENTRY_POINT_CAPTURED] = true }
    }

    suspend fun recordEntryPointAttempt() {
        dataStore.edit { prefs -> prefs[ENTRY_POINT_ATTEMPTS] = (prefs[ENTRY_POINT_ATTEMPTS] ?: 0) + 1 }
    }

    private companion object {
        val ENTRY_POINT_CAPTURED = booleanPreferencesKey("entryPointCaptured")
        val ENTRY_POINT_ATTEMPTS = intPreferencesKey("entryPointAttempts")
    }
}
