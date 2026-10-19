package com.untangle.core.datastore.install

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.dataOrEmpty
import com.untangle.core.datastore.di.InstallDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 설치 단위 마커 가운데 쓰는 피처(login)와 읽는 피처(todo)가 다른 것. 로그아웃·계정 삭제 어느 경로도
 * 지우지 않는다(`clear()`가 없다).
 */
@Singleton
class InstallPreferencesDataSource @Inject constructor(
    @InstallDataStore private val dataStore: DataStore<Preferences>,
) {

    /** 설명용 할 일을 시드한 논리적 날짜 `'YYYY-MM-DD'`, 시드 전이면 null. */
    val sampleSeededDay: Flow<String?> = dataStore.dataOrEmpty().map { prefs -> prefs[SAMPLE_SEEDED_DAY] }

    /** 처음 값을 유지한다 — 재시도·재로그인이 시드한 날을 뒤로 밀지 않는다. */
    suspend fun recordSampleSeededDay(day: String) {
        dataStore.edit { prefs ->
            if (prefs[SAMPLE_SEEDED_DAY] == null) prefs[SAMPLE_SEEDED_DAY] = day
        }
    }

    private companion object {
        val SAMPLE_SEEDED_DAY = stringPreferencesKey("sampleSeededDay")
    }
}
