package com.untangle.core.datastore.install

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.ScriptedDataStore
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
 * 강등 방향이 **`captured=false`** 인 것이 핵심이다 — 손상된 스토어에서 `true`로 내려가면 그 설치는 영영
 * 계측되지 않는데, `false`는 같은 값을 한 번 더 세팅할 뿐이다(referrer는 90일간 불변).
 */
class InstallPreferencesDataSourceTest {

    private companion object {
        val ENTRY_POINT_CAPTURED = booleanPreferencesKey("entryPointCaptured")
        val ENTRY_POINT_ATTEMPTS = intPreferencesKey("entryPointAttempts")
        val ONBOARDING_PENDING_SINCE = stringPreferencesKey("onboardingPendingSince")
        val SAMPLE_SEEDED_DAY = stringPreferencesKey("sampleSeededDay")
        val ONBOARDING_COMPLETED_SENT = booleanPreferencesKey("onboardingCompletedSent")
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var source: InstallPreferencesDataSource

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "install.preferences_pb")
        }
        source = InstallPreferencesDataSource(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun entryPointCapture_defaultsToNotCapturedWithZeroAttempts() = runTest {
        assertThat(source.entryPointCapture.first()).isEqualTo(EntryPointCapture(captured = false, attempts = 0))
    }

    /** 키 이름이 바뀌면 기존 설치의 마커가 조용히 초기화된다 — wire 이름 자체가 계약이다. */
    @Test
    fun markEntryPointCaptured_persistsUnderContractKey() = runTest {
        source.markEntryPointCaptured()

        assertThat(source.entryPointCapture.first().captured).isTrue()
        assertThat(dataStore.data.first()[ENTRY_POINT_CAPTURED]).isTrue()
    }

    @Test
    fun recordEntryPointAttempt_incrementsUnderContractKey() = runTest {
        source.recordEntryPointAttempt()
        source.recordEntryPointAttempt()

        assertThat(source.entryPointCapture.first().attempts).isEqualTo(2)
        assertThat(dataStore.data.first()[ENTRY_POINT_ATTEMPTS]).isEqualTo(2)
    }

    @Test
    fun armOnboardingCompletion_emitsPendingSinceUnderContractKeys() = runTest {
        assertThat(source.onboardingPendingSince.first()).isNull()
        assertThat(source.sampleSeededDay.first()).isNull()

        source.armOnboardingCompletion(since = "2026-09-30T01:00:00.000Z", seededDay = "2026-09-30")

        assertThat(source.onboardingPendingSince.first()).isEqualTo("2026-09-30T01:00:00.000Z")
        assertThat(source.sampleSeededDay.first()).isEqualTo("2026-09-30")
        assertThat(dataStore.data.first()[ONBOARDING_PENDING_SINCE]).isEqualTo("2026-09-30T01:00:00.000Z")
        assertThat(dataStore.data.first()[SAMPLE_SEEDED_DAY]).isEqualTo("2026-09-30")
    }

    @Test
    fun armOnboardingCompletion_keepsFirstRecordWhenAlreadyPending() = runTest {
        source.armOnboardingCompletion(since = "2026-09-30T01:00:00.000Z", seededDay = "2026-09-30")
        source.armOnboardingCompletion(since = "2026-10-01T02:00:00.000Z", seededDay = "2026-10-01")

        assertThat(source.onboardingPendingSince.first()).isEqualTo("2026-09-30T01:00:00.000Z")
        assertThat(source.sampleSeededDay.first()).isEqualTo("2026-09-30")
        assertThat(dataStore.data.first()[SAMPLE_SEEDED_DAY]).isEqualTo("2026-09-30")
    }

    @Test
    fun markOnboardingCompleted_clearsPending_keepsSentAndSeededDay() = runTest {
        source.armOnboardingCompletion(since = "2026-09-30T01:00:00.000Z", seededDay = "2026-09-30")

        source.markOnboardingCompleted()

        assertThat(source.onboardingPendingSince.first()).isNull()
        assertThat(dataStore.data.first()[ONBOARDING_COMPLETED_SENT]).isTrue()
        assertThat(dataStore.data.first()[SAMPLE_SEEDED_DAY]).isEqualTo("2026-09-30")
    }

    @Test
    fun armOnboardingCompletion_doesNotRearmAfterSent() = runTest {
        source.markOnboardingCompleted()

        source.armOnboardingCompletion(since = "2026-09-30T01:00:00.000Z", seededDay = "2026-09-30")

        assertThat(source.onboardingPendingSince.first()).isNull()
        assertThat(dataStore.data.first()[ONBOARDING_PENDING_SINCE]).isNull()
    }

    @Test
    fun readFailure_degradesToNotCaptured_andIsNotTerminal() = runTest {
        val store = ScriptedDataStore(
            listOf(
                flow { throw IOException("read failed") },
                flow {
                    emit(preferencesOf(ENTRY_POINT_CAPTURED to true, ENTRY_POINT_ATTEMPTS to 1))
                    awaitCancellation()
                },
            ),
        )

        InstallPreferencesDataSource(store).entryPointCapture.test(timeout = 5.seconds) {
            assertThat(awaitItem()).isEqualTo(EntryPointCapture(captured = false, attempts = 0)) // 강등
            assertThat(awaitItem()).isEqualTo(EntryPointCapture(captured = true, attempts = 1)) // 재수집
            cancelAndIgnoreRemainingEvents()
        }
    }
}
