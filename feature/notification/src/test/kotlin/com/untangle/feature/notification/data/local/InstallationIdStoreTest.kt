package com.untangle.feature.notification.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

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
    fun `토큰 삭제 미완료 표지는 켜고 끈 값이 남는다`() = runTest {
        assertThat(store.isTokenDeletePending()).isFalse()

        store.setTokenDeletePending(true)
        assertThat(store.isTokenDeletePending()).isTrue()

        store.setTokenDeletePending(false)
        assertThat(store.isTokenDeletePending()).isFalse()
    }

    @Test
    fun `renew 는 같은 계정이라도 새 id 를 만들어 저장한다`() = runTest {
        val first = store.idFor("acct-1")

        val renewed = store.renew("acct-1")

        assertThat(renewed).isNotEqualTo(first)
        assertThat(store.idFor("acct-1")).isEqualTo(renewed)
    }
}
