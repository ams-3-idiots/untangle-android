package com.untangle.feature.login.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.KeyHandoff
import com.untangle.core.datastore.PreferencesStoreFactory
import com.untangle.core.datastore.SharedStore
import com.untangle.core.datastore.dataOrEmpty
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** 설치 수명 — 로그아웃·계정 삭제 어느 경로도 지우지 않는다(`clear()`가 없다). */
@Singleton
internal class OnboardingPreferencesDataSource(private val dataStore: DataStore<Preferences>) {

    @Inject
    constructor(factory: PreferencesStoreFactory) : this(
        factory.create(FILE, KeyHandoff(SharedStore.Install, setOf(PENDING_SINCE, COMPLETED_SENT))),
    )

    /** 전송 기록이 서면 null — 대기 값이 남아 있어도 다시 켜지지 않는다. */
    val pendingSince: Flow<String?> = dataStore.dataOrEmpty().map { prefs ->
        if (prefs[COMPLETED_SENT] == true) null else prefs[PENDING_SINCE]
    }

    // 재시도·재로그인이 대기 시각을 뒤로 밀지 않게 처음 값을 유지한다.
    suspend fun arm(since: String) {
        dataStore.edit { prefs ->
            if (prefs[COMPLETED_SENT] == true || prefs[PENDING_SINCE] != null) return@edit
            prefs[PENDING_SINCE] = since
        }
    }

    suspend fun markCompleted() {
        dataStore.edit { prefs ->
            prefs.remove(PENDING_SINCE)
            prefs[COMPLETED_SENT] = true
        }
    }

    private companion object {
        const val FILE = "untangle_onboarding"
        val PENDING_SINCE = stringPreferencesKey("onboardingPendingSince")
        val COMPLETED_SENT = booleanPreferencesKey("onboardingCompletedSent")
    }
}
