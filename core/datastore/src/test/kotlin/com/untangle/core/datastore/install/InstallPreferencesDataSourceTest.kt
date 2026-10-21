package com.untangle.core.datastore.install

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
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
class InstallPreferencesDataSourceTest {

    private companion object {
        val SAMPLE_SEEDED_DAY = stringPreferencesKey("sampleSeededDay")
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
    fun sampleSeededDay_isNullWhenUnset() = runTest {
        assertThat(source.sampleSeededDay.first()).isNull()
    }

    @Test
    fun recordSampleSeededDay_persistsUnderWireKey() = runTest {
        source.recordSampleSeededDay("2026-09-30")

        assertThat(source.sampleSeededDay.first()).isEqualTo("2026-09-30")
        assertThat(dataStore.data.first()[SAMPLE_SEEDED_DAY]).isEqualTo("2026-09-30")
    }

    @Test
    fun recordSampleSeededDay_keepsFirstValueOnSecondCall() = runTest {
        source.recordSampleSeededDay("2026-09-30")
        source.recordSampleSeededDay("2026-10-01")

        assertThat(source.sampleSeededDay.first()).isEqualTo("2026-09-30")
        assertThat(dataStore.data.first()[SAMPLE_SEEDED_DAY]).isEqualTo("2026-09-30")
    }
}
