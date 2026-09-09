package com.untangle.core.datastore.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.ScriptedDataStore
import com.untangle.core.datastore.failingRead
import com.untangle.core.datastore.hangingRead
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

/**
 * 강등 방향이 **`true`(수집)** 인 것이 이 파일의 핵심이다 — 손상된 스토어는 "거부 기록이 없다"는
 * 점에서 신규 설치와 구분되지 않으므로 `false` 로 내려가면 알아채지 못하는 전면 수집 중단이 된다.
 */
class SettingsPreferencesDataSourceTest {

    private companion object {
        val SESSION_RECORDING_ENABLED = booleanPreferencesKey("sessionRecordingEnabled")
        val NOTIFICATION_PERMISSION_ASKED = booleanPreferencesKey("notificationPermissionAsked")
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var source: SettingsPreferencesDataSource

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "settings.preferences_pb")
        }
        source = SettingsPreferencesDataSource(dataStore)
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
    fun setSessionRecordingEnabled_roundTripsBothWays() = runTest {
        source.setSessionRecordingEnabled(false)
        assertThat(source.sessionRecordingEnabled.first()).isFalse()
        assertThat(dataStore.data.first()[SESSION_RECORDING_ENABLED]).isFalse()

        source.setSessionRecordingEnabled(true)
        assertThat(source.sessionRecordingEnabled.first()).isTrue()
    }

    @Test
    fun notificationPermissionAsked_defaultsToFalse() = runTest {
        assertThat(source.notificationPermissionAsked.first()).isFalse()
    }

    @Test
    fun markNotificationPermissionAsked_emitsTrue() = runTest {
        source.markNotificationPermissionAsked()
        assertThat(source.notificationPermissionAsked.first()).isTrue()
        assertThat(dataStore.data.first()[NOTIFICATION_PERMISSION_ASKED]).isTrue()
    }

    /** 다른 스토어들과 반대 방향인 것이 의도된 비대칭이다. */
    @Test
    fun readFailure_degradesToTrue() = runTest {
        val store = ScriptedDataStore(listOf(failingRead(), hangingRead()))

        SettingsPreferencesDataSource(store).sessionRecordingEnabled.test(timeout = 5.seconds) {
            assertThat(awaitItem()).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun readFailure_isNotTerminal_laterOptOutStillArrives() = runTest {
        val store = ScriptedDataStore(
            listOf(
                flow { throw IOException("read failed") },
                flow {
                    emit(preferencesOf(SESSION_RECORDING_ENABLED to false))
                    awaitCancellation()
                },
            ),
        )

        SettingsPreferencesDataSource(store).sessionRecordingEnabled.test(timeout = 5.seconds) {
            assertThat(awaitItem()).isTrue() // 강등
            assertThat(awaitItem()).isFalse() // 사용자의 거부가 도착한다
            cancelAndIgnoreRemainingEvents()
        }
    }
}
