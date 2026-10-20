package com.untangle.core.datastore.user

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.ScriptedDataStore
import com.untangle.core.datastore.failingRead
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
import java.io.IOException

/** 저장 키는 wire 이름을 고정하려고 의도적으로 복제한다(바뀌면 기존 설치의 값이 조용히 사라진다). */
class UserPreferencesDataSourceTest {

    private companion object {
        val ACCESS_TOKEN = stringPreferencesKey("accessToken")
        val REFRESH_TOKEN = stringPreferencesKey("refreshToken")
        val USER_ID = stringPreferencesKey("userId")
        val OTHER = stringPreferencesKey("other")

        val SESSION = StoredSession(
            accessToken = "access-1",
            refreshToken = "refresh-1",
            userId = "user-1",
        )
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var source: UserPreferencesDataSource

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "user.preferences_pb")
        }
        source = UserPreferencesDataSource(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun legacySession_readsTheRawTokenKeys() = runTest {
        dataStore.edit {
            it[ACCESS_TOKEN] = "access-1"
            it[REFRESH_TOKEN] = "refresh-1"
            it[USER_ID] = "user-1"
        }

        assertThat(source.legacySession()).isEqualTo(SESSION)
    }

    @Test
    fun legacySession_isNullWhenNothingIsStoredOrEitherTokenIsMissingOrBlank() = runTest {
        assertThat(source.legacySession()).isNull()

        dataStore.edit { it[ACCESS_TOKEN] = "access-1" }
        assertThat(source.legacySession()).isNull()

        dataStore.edit {
            it.remove(ACCESS_TOKEN)
            it[REFRESH_TOKEN] = "refresh-1"
        }
        assertThat(source.legacySession()).isNull()

        dataStore.edit { it[ACCESS_TOKEN] = "   " }
        assertThat(source.legacySession()).isNull()
    }

    @Test
    fun legacySession_rethrowsAReadFailureInsteadOfFoldingItToNull() = runTest {
        val unreadable = UserPreferencesDataSource(ScriptedDataStore(listOf(failingRead())))

        val failure = runCatching { unreadable.legacySession() }.exceptionOrNull()

        assertThat(failure).isInstanceOf(IOException::class.java)
    }

    @Test
    fun clearLegacySession_removesOnlyTheThreeTokenKeys() = runTest {
        dataStore.edit {
            it[ACCESS_TOKEN] = "access-1"
            it[REFRESH_TOKEN] = "refresh-1"
            it[USER_ID] = "user-1"
        }
        dataStore.edit { it[OTHER] = "kept" }

        source.clearLegacySession()

        val prefs = dataStore.data.first()
        assertThat(prefs[ACCESS_TOKEN]).isNull()
        assertThat(prefs[REFRESH_TOKEN]).isNull()
        assertThat(prefs[USER_ID]).isNull()
        assertThat(prefs[OTHER]).isEqualTo("kept")
    }
}
