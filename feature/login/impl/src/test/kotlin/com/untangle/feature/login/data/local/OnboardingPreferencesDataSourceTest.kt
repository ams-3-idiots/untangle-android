package com.untangle.feature.login.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 저장 키는 wire 이름을 고정하려고 의도적으로 복제한다(바뀌면 기존 설치의 값이 조용히 사라진다). */
class OnboardingPreferencesDataSourceTest {

    private companion object {
        val ONBOARDING_PENDING_SINCE = stringPreferencesKey("onboardingPendingSince")
        val ONBOARDING_COMPLETED_SENT = booleanPreferencesKey("onboardingCompletedSent")
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var source: OnboardingPreferencesDataSource

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "onboarding.preferences_pb")
        }
        source = OnboardingPreferencesDataSource(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun `arm은 wire 키로 대기 시각을 내보낸다`() = runTest {
        assertThat(source.pendingSince.first()).isNull()

        source.arm(since = "2026-09-30T01:00:00.000Z")

        assertThat(source.pendingSince.first()).isEqualTo("2026-09-30T01:00:00.000Z")
        assertThat(dataStore.data.first()[ONBOARDING_PENDING_SINCE]).isEqualTo("2026-09-30T01:00:00.000Z")
    }

    @Test
    fun `이미 대기 중이면 처음 값을 유지한다`() = runTest {
        source.arm(since = "2026-09-30T01:00:00.000Z")
        source.arm(since = "2026-10-01T02:00:00.000Z")

        assertThat(source.pendingSince.first()).isEqualTo("2026-09-30T01:00:00.000Z")
    }

    @Test
    fun `markCompleted는 대기를 지우고 전송 기록을 남긴다`() = runTest {
        source.arm(since = "2026-09-30T01:00:00.000Z")

        source.markCompleted()

        assertThat(source.pendingSince.first()).isNull()
        assertThat(dataStore.data.first()[ONBOARDING_PENDING_SINCE]).isNull()
        assertThat(dataStore.data.first()[ONBOARDING_COMPLETED_SENT]).isTrue()
    }

    @Test
    fun `전송 기록이 있으면 다시 arm하지 않는다`() = runTest {
        source.markCompleted()

        source.arm(since = "2026-09-30T01:00:00.000Z")

        assertThat(source.pendingSince.first()).isNull()
        assertThat(dataStore.data.first()[ONBOARDING_PENDING_SINCE]).isNull()
    }

    @Test
    fun `전송 기록이 서면 파일에 남은 대기 값도 null로 보인다`() = runTest {
        dataStore.edit {
            it[ONBOARDING_PENDING_SINCE] = "2026-09-30T01:00:00.000Z"
            it[ONBOARDING_COMPLETED_SENT] = true
        }

        assertThat(source.pendingSince.first()).isNull()
    }
}
