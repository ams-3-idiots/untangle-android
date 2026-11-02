package com.untangle.core.datastore.sync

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
class SyncStatusPreferencesDataSourceTest {

    private companion object {
        val LAST_SYNC_SUCCESS_AT = stringPreferencesKey("lastSyncSuccessAt")
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var source: SyncStatusPreferencesDataSource

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "sync_status.preferences_pb")
        }
        source = SyncStatusPreferencesDataSource(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun lastSyncSuccessAt_roundTripsUnderWireKey_andClears() = runTest {
        assertThat(source.lastSyncSuccessAt.first()).isNull()

        source.recordSyncSucceeded("2026-11-01T01:09:00.000Z")

        assertThat(source.lastSyncSuccessAt.first()).isEqualTo("2026-11-01T01:09:00.000Z")
        assertThat(dataStore.data.first()[LAST_SYNC_SUCCESS_AT]).isEqualTo("2026-11-01T01:09:00.000Z")

        source.clear()

        assertThat(source.lastSyncSuccessAt.first()).isNull()
    }
}
