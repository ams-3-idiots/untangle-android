package com.untangle.feature.notification.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.google.common.truth.Truth.assertThat
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class NotificationDataStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: NotificationDataStore

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "untangle_notification_installation.preferences_pb")
        }
        store = NotificationDataStore(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun `설치 id 는 한 번 만들면 그대로다`() = runTest {
        val first = store.installationId()

        assertThat(store.installationId()).isEqualTo(first)
    }

    @Test
    fun `currentId 는 저장된 설치 id 만 돌려주고 만들지 않으며 clear 뒤에는 null 이다`() = runTest {
        assertThat(store.currentId()).isNull()
        val id = store.installationId()

        assertThat(store.currentId()).isEqualTo(id)
        store.clear()
        assertThat(store.currentId()).isNull()
    }

    @Test
    fun `clear 는 토큰 소유 계정과 설치 id 를 함께 비워 다음 id 가 새로 만들어진다`() = runTest {
        val first = store.installationId()
        store.setTokenOwner("acct-1")
        assertThat(store.tokenOwner()).isEqualTo("acct-1")

        store.clear()

        assertThat(store.tokenOwner()).isNull()
        assertThat(store.installationId()).isNotEqualTo(first)
    }

    @Test
    fun `읽기가 실패하면 예외를 던지고 설치 id 를 새로 쓰지 않는다`() = runTest {
        val failing = mockk<DataStore<Preferences>>()
        every { failing.data } returns flow { throw IOException("disk") }
        val store = NotificationDataStore(failing)

        assertThat(runCatching { store.installationId() }.exceptionOrNull()).isInstanceOf(IOException::class.java)
        assertThat(runCatching { store.tokenOwner() }.exceptionOrNull()).isInstanceOf(IOException::class.java)
        assertThat(runCatching { store.currentId() }.exceptionOrNull()).isInstanceOf(IOException::class.java)

        coVerify(exactly = 0) { failing.updateData(any()) }
    }
}
