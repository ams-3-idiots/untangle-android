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
 * 리마인더는 읽기 실패에서도 **`true`(켜짐)** 로 강등한다 — 켠 적 없는 토글 때문에 알림이 사라지면
 * 사용자가 원인을 짐작할 수 없다. 저장 키는 wire 이름을 고정하려고 의도적으로 복제한다.
 */
class SettingsPreferencesDataSourceTest {

    private companion object {
        val REMINDER_ENABLED = booleanPreferencesKey("reminderEnabled")
        val MARKETING_CONSENT = booleanPreferencesKey("marketingConsent")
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

    @Test
    fun marketingConsent_isNullUntilAnsweredThenRoundTrips() = runTest {
        assertThat(source.marketingConsent.first()).isNull()

        source.setMarketingConsent(false)
        assertThat(source.marketingConsent.first()).isFalse()
        assertThat(dataStore.data.first()[MARKETING_CONSENT]).isFalse()

        source.setMarketingConsent(true)
        assertThat(source.marketingConsent.first()).isTrue()
    }

    @Test
    fun readFailure_degradesToTrue() = runTest {
        val store = ScriptedDataStore(listOf(failingRead(), hangingRead()))

        SettingsPreferencesDataSource(store).reminderEnabled.test(timeout = 5.seconds) {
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
                    emit(preferencesOf(REMINDER_ENABLED to false))
                    awaitCancellation()
                },
            ),
        )

        SettingsPreferencesDataSource(store).reminderEnabled.test(timeout = 5.seconds) {
            assertThat(awaitItem()).isTrue() // 강등
            assertThat(awaitItem()).isFalse() // 사용자의 거부가 도착한다
            cancelAndIgnoreRemainingEvents()
        }
    }
}
