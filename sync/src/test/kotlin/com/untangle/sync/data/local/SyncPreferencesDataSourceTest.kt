package com.untangle.sync.data.local

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** 저장 키는 wire 이름을 고정하려고 의도적으로 복제한다(바뀌면 기존 설치의 값이 조용히 사라진다). */
class SyncPreferencesDataSourceTest {

    private companion object {
        val LAST_SYNCED_ACCOUNT_ID = stringPreferencesKey("lastSyncedAccountId")
        val LAST_SYNC_SUCCESS_AT = stringPreferencesKey("lastSyncSuccessAt")
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var source: SyncPreferencesDataSource

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "sync.preferences_pb")
        }
        source = SyncPreferencesDataSource(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun lastSyncedAccountId_isNullWhenUnset() = runTest {
        assertThat(source.lastSyncedAccountId.first()).isNull()
    }

    @Test
    fun markTaskSyncSuccess_persistsBothValuesUnderWireKeys() = runTest {
        source.markTaskSyncSuccess(accountId = "user-1", at = "2026-10-05T00:00:00.000Z")

        assertThat(source.lastSyncedAccountId.first()).isEqualTo("user-1")
        val prefs = dataStore.data.first()
        assertThat(prefs[LAST_SYNCED_ACCOUNT_ID]).isEqualTo("user-1")
        assertThat(prefs[LAST_SYNC_SUCCESS_AT]).isEqualTo("2026-10-05T00:00:00.000Z")
    }

    @Test
    fun markTaskSyncSuccess_overwritesThePreviousAccountAndTime() = runTest {
        source.markTaskSyncSuccess(accountId = "user-1", at = "2026-10-05T00:00:00.000Z")
        source.markTaskSyncSuccess(accountId = "user-2", at = "2026-10-06T00:00:00.000Z")

        assertThat(source.lastSyncedAccountId.first()).isEqualTo("user-2")
        assertThat(dataStore.data.first()[LAST_SYNC_SUCCESS_AT]).isEqualTo("2026-10-06T00:00:00.000Z")
    }

    @Test
    fun `clear는 동기화 기록을 비운다`() = runTest {
        source.markTaskSyncSuccess(accountId = "user-1", at = "2026-10-05T00:00:00.000Z")

        source.clear()

        assertThat(dataStore.data.first().asMap()).isEmpty()
        assertThat(source.lastSyncedAccountId.first()).isNull()
    }

    @Test
    fun `clear는 쓰기 실패를 호출자에게 전달한다`() = runTest {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>(), any()) } returns 0
        val failing: DataStore<Preferences> = mockk {
            every { data } returns emptyFlow()
            coEvery { updateData(any()) } throws IOException("disk")
        }

        try {
            assertThat(runCatching { SyncPreferencesDataSource(failing).clear() }.isFailure).isTrue()
        } finally {
            unmockkStatic(Log::class)
        }
    }
}
