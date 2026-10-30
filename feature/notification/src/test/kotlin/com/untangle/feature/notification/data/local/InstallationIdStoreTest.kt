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

class InstallationIdStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: InstallationIdStore

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "untangle_notification_installation.preferences_pb")
        }
        store = InstallationIdStore(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun `같은 계정은 같은 설치 id 를 돌려준다`() = runTest {
        val first = store.idFor("acct-1")

        assertThat(store.idFor("acct-1")).isEqualTo(first)
    }

    @Test
    fun `다른 계정이 오면 새 설치 id 를 만든다`() = runTest {
        val first = store.idFor("acct-1")

        val second = store.idFor("acct-2")

        assertThat(second).isNotEqualTo(first)
        assertThat(store.idFor("acct-2")).isEqualTo(second)
    }

    @Test
    fun `currentId 는 그 계정이 만든 설치 id 만 돌려주고 만들지 않는다`() = runTest {
        assertThat(store.currentId("acct-1")).isNull()
        val id = store.idFor("acct-1")

        assertThat(store.currentId("acct-1")).isEqualTo(id)
        assertThat(store.currentId("acct-2")).isNull()
        assertThat(store.idFor("acct-1")).isEqualTo(id)
    }

    @Test
    fun `토큰 소유 계정은 적은 값이 남고 null 로 지운다`() = runTest {
        assertThat(store.tokenOwner()).isNull()

        store.setTokenOwner("acct-1")
        assertThat(store.tokenOwner()).isEqualTo("acct-1")

        store.setTokenOwner(null)
        assertThat(store.tokenOwner()).isNull()
    }

    @Test
    fun `renew 는 같은 계정이라도 새 id 를 만들어 저장한다`() = runTest {
        val first = store.idFor("acct-1")

        val renewed = store.renew("acct-1")

        assertThat(renewed).isNotEqualTo(first)
        assertThat(store.idFor("acct-1")).isEqualTo(renewed)
    }

    @Test
    fun `읽기가 실패하면 예외를 던지고 설치 id 를 새로 쓰지 않는다`() = runTest {
        val failing = mockk<DataStore<Preferences>>()
        every { failing.data } returns flow { throw IOException("disk") }
        val store = InstallationIdStore(failing)

        assertThat(runCatching { store.idFor("acct-1") }.exceptionOrNull()).isInstanceOf(IOException::class.java)
        assertThat(runCatching { store.tokenOwner() }.exceptionOrNull()).isInstanceOf(IOException::class.java)
        assertThat(runCatching { store.currentId("acct-1") }.exceptionOrNull()).isInstanceOf(IOException::class.java)

        coVerify(exactly = 0) { failing.updateData(any()) }
    }
}
