package com.untangle.feature.settings.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** 저장 키는 wire 이름을 고정하려고 의도적으로 복제한다(바뀌면 기존 설치의 값이 조용히 사라진다). */
class PrivacyPreferencesDataSourceTest {

    private companion object {
        val SESSION_RECORDING_ENABLED = booleanPreferencesKey("sessionRecordingEnabled")
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var source: PrivacyPreferencesDataSource

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "privacy.preferences_pb")
        }
        source = PrivacyPreferencesDataSource(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    /** 처리방침이 약속한 것은 사전 동의가 아니라 거부권이다. */
    @Test
    fun sessionRecordingEnabled_defaultsToTrue() = runTest {
        assertThat(source.sessionRecordingEnabled.first()).isTrue()
    }

    @Test
    fun setSessionRecordingEnabled_roundTripsBothWaysUnderWireKey() = runTest {
        source.setSessionRecordingEnabled(false)
        assertThat(source.sessionRecordingEnabled.first()).isFalse()
        assertThat(dataStore.data.first()[SESSION_RECORDING_ENABLED]).isFalse()

        source.setSessionRecordingEnabled(true)
        assertThat(source.sessionRecordingEnabled.first()).isTrue()
    }

    /** 손상된 스토어는 거부 기록이 없는 신규 설치와 구분되지 않는다 — `false`로 내려가면 알아채지 못하는 수집 중단이 된다. */
    @Test
    fun readFailure_degradesToTrue_andLaterOptOutStillArrives() = runTest {
        val store = failingOnceThen(preferencesOf(SESSION_RECORDING_ENABLED to false))

        assertThat(PrivacyPreferencesDataSource(store).sessionRecordingEnabled.take(2).toList())
            .containsExactly(true, false).inOrder()
    }
}

/** 첫 수집은 읽기 실패, 다음 수집부터 [then]을 내보낸다 — 파일 기반 스토어는 원할 때 읽기를 실패시킬 수 없다. */
private fun failingOnceThen(then: Preferences) = object : DataStore<Preferences> {
    private var attempts = 0

    override val data: Flow<Preferences> = flow {
        if (attempts++ == 0) throw IOException("read failed") else emit(then)
    }

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        error("read-only")
}
