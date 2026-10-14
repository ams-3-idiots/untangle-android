package com.untangle.core.datastore.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.ScriptedDataStore
import com.untangle.core.datastore.failingRead
import com.untangle.core.datastore.hangingRead
import kotlinx.coroutines.async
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
        val NOTIFICATION_PERMISSION_REQUEST_COUNT = intPreferencesKey("notificationPermissionRequestCount")
        val REMINDER_ENABLED = booleanPreferencesKey("reminderEnabled")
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
    fun notificationPermissionRequestCount_defaultsToZero() = runTest {
        assertThat(source.notificationPermissionRequestCount.first()).isEqualTo(0)
    }

    /** 2에 이르면 더 묻지 않는 판정이 이 값 하나에 걸려 있어, 요청마다 정확히 1씩 올라야 한다. */
    @Test
    fun tryIncrementNotificationPermissionRequestCount_stopsAtLimit() = runTest {
        assertThat(source.tryIncrementNotificationPermissionRequestCount(2)).isTrue()
        assertThat(source.notificationPermissionRequestCount.first()).isEqualTo(1)

        assertThat(source.tryIncrementNotificationPermissionRequestCount(2)).isTrue()
        assertThat(source.notificationPermissionRequestCount.first()).isEqualTo(2)
        assertThat(dataStore.data.first()[NOTIFICATION_PERMISSION_REQUEST_COUNT]).isEqualTo(2)
    }

    /** 켠 적 없는 토글 때문에 알림이 안 오면 사용자가 원인을 짐작할 수 없다. */
    @Test
    fun reminderEnabled_defaultsToTrue() = runTest {
        assertThat(source.reminderEnabled.first()).isTrue()
    }

    @Test
    fun setReminderEnabled_roundTripsBothWays() = runTest {
        source.setReminderEnabled(false)
        assertThat(source.reminderEnabled.first()).isFalse()
        assertThat(dataStore.data.first()[REMINDER_ENABLED]).isFalse()

        source.setReminderEnabled(true)
        assertThat(source.reminderEnabled.first()).isTrue()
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

    @Test
    fun concurrentConsumers_shareOneRemainingRequest() = runTest {
        assertThat(source.tryIncrementNotificationPermissionRequestCount(2)).isTrue()
        val results = List(10) { async(Dispatchers.Default) { source.tryIncrementNotificationPermissionRequestCount(2) } }
            .map { it.await() }
        assertThat(results.count { it }).isEqualTo(1)
        assertThat(source.notificationPermissionRequestCount.first()).isEqualTo(2)
    }
}
