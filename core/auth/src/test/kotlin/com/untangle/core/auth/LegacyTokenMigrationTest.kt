package com.untangle.core.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.user.UserPreferencesDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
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
import java.util.concurrent.atomic.AtomicInteger

class LegacyTokenMigrationTest {

    private companion object {
        val ACCESS_KEY = stringPreferencesKey("accessToken")
        val REFRESH_KEY = stringPreferencesKey("refreshToken")
        val USER_ID_KEY = stringPreferencesKey("userId")
        val FEEDBACK_PROMPT_DAY_KEY = stringPreferencesKey("feedbackPromptDay")

        const val FEEDBACK_PROMPT_DAY = "2026-10-01"

        val OLD = AuthTokens(accessToken = "old-access", refreshToken = "old-refresh", userId = "old-user")
        val CURRENT = AuthTokens(accessToken = "new-access", refreshToken = "new-refresh", userId = "new-user")
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val jobs = mutableListOf<Job>()
    private lateinit var oldStore: DataStore<Preferences>
    private lateinit var flakyOldStore: FlakyDataStore
    private lateinit var legacy: UserPreferencesDataSource

    private val newFile get() = File(tempFolder.root, "auth.preferences_pb")

    @Before
    fun setUp() {
        oldStore = PreferenceDataStoreFactory.create(scope = newScope()) {
            File(tempFolder.root, "user.preferences_pb")
        }
        flakyOldStore = FlakyDataStore(oldStore)
        legacy = UserPreferencesDataSource(flakyOldStore)
    }

    @After
    fun tearDown() {
        jobs.forEach { it.cancel() }
    }

    @Test
    fun `옛 토큰이 없으면 새 파일은 세션 없음이다`() = runTest {
        val opened = open()

        assertThat(opened.store.session.first()).isNull()
    }

    @Test
    fun `옛 토큰이 있고 새 파일이 비면 첫 값이 옛 토큰이고 옛 토큰 키만 지워진다`() = runTest {
        seedOld(OLD)

        val opened = open()

        assertThat(opened.store.session.first()).isEqualTo(OLD)
        assertLegacyTokensCleared()
    }

    @Test
    fun `새 파일에 세션이 있으면 옛 토큰으로 덮지 않고 옛 토큰 키만 지운다`() = runTest {
        seedNew(CURRENT)
        seedOld(OLD)

        val opened = open()

        assertThat(opened.store.session.first()).isEqualTo(CURRENT)
        assertLegacyTokensCleared()
    }

    @Test
    fun `옛 키를 지우다 멈추면 첫 수집은 실패하고 같은 store의 다음 수집이 같은 토큰으로 마무리한다`() = runTest {
        seedOld(OLD)
        flakyOldStore.failWrites = true
        val opened = open()

        val firstFailure = opened.store.firstFailure()

        assertThat(firstFailure).isInstanceOf(IOException::class.java)
        flakyOldStore.failWrites = false
        assertThat(opened.store.session.first()).isEqualTo(OLD)
        assertLegacyTokensCleared()
    }

    @Test
    fun `옛 키를 지우다 멈추면 복사는 새 파일에 커밋돼 있고 다시 열면 같은 토큰으로 끝난다`() = runTest {
        seedOld(OLD)
        flakyOldStore.failWrites = true
        val interrupted = open()
        assertThat(interrupted.store.firstFailure()).isInstanceOf(IOException::class.java)
        interrupted.close()
        flakyOldStore.failWrites = false

        val copied = rawNew()
        assertThat(copied[ACCESS_KEY]).isEqualTo(OLD.accessToken)
        assertThat(copied[REFRESH_KEY]).isEqualTo(OLD.refreshToken)
        assertThat(copied[USER_ID_KEY]).isEqualTo(OLD.userId)
        assertThat(oldPrefs()[ACCESS_KEY]).isEqualTo(OLD.accessToken)

        val reopened = open()

        assertThat(reopened.store.session.first()).isEqualTo(OLD)
        assertLegacyTokensCleared()
    }

    @Test
    fun `새 파일에 같은 세션이 있고 옛 키가 남은 채 열어도 같은 토큰으로 끝나고 옛 키가 사라진다`() = runTest {
        seedNew(OLD)
        seedOld(OLD)

        val opened = open()

        assertThat(opened.store.session.first()).isEqualTo(OLD)
        assertLegacyTokensCleared()
    }

    @Test
    fun `옛 파일 읽기가 IOException이면 수집이 실패하고 옛 토큰은 지워지지 않고 새 파일은 비어 있다`() = runTest {
        seedOld(OLD)
        flakyOldStore.failReads = true
        val opened = open()

        val failure = opened.store.firstFailure()

        assertThat(failure).isInstanceOf(IOException::class.java)
        assertThat(flakyOldStore.writes.get()).isEqualTo(0)
        assertThat(oldPrefs()[ACCESS_KEY]).isEqualTo(OLD.accessToken)
        opened.close()
        assertThat(rawNew().asMap()).isEmpty()
    }

    @Test
    fun `새 파일에 세션이 있으면 옛 파일 읽기가 IOException이어도 세션이 나오고 옛 키는 남는다`() = runTest {
        seedNew(OLD)
        seedOld(OLD)
        flakyOldStore.failReads = true

        val opened = open()

        assertThat(opened.store.session.first()).isEqualTo(OLD)
        assertThat(oldPrefs()[ACCESS_KEY]).isEqualTo(OLD.accessToken)
    }

    @Test
    fun `옛 파일 읽기 에러가 풀리면 같은 store의 다음 수집이 옛 토큰을 옮긴다`() = runTest {
        seedOld(OLD)
        flakyOldStore.failReads = true
        val opened = open()
        assertThat(opened.store.firstFailure()).isInstanceOf(IOException::class.java)

        flakyOldStore.failReads = false

        assertThat(opened.store.session.first()).isEqualTo(OLD)
        assertLegacyTokensCleared()
    }

    @Test
    fun `세션을 비우고 다시 열어도 옛 토큰이 되살아나지 않는다`() = runTest {
        seedOld(OLD)
        val first = open()
        assertThat(first.store.session.first()).isEqualTo(OLD)
        first.store.clear()
        first.close()

        val second = open()

        assertThat(second.store.session.first()).isNull()
    }

    /**
     * 같은 파일에 DataStore를 다시 열려면 이전 스코프를 취소하고 그 Job을 join해야 한다 —
     * 아니면 "multiple DataStores active for the same file"로 실패한다.
     */
    private inner class Opened {
        private val job = newJob()
        val store = AuthTokenStore(
            authDataStore(legacy, CoroutineScope(Dispatchers.IO + job)) { newFile },
        )

        suspend fun close() {
            job.cancel()
            job.join()
        }
    }

    private fun open() = Opened()

    private fun newJob(): Job = SupervisorJob().also { jobs += it }

    private fun newScope(): CoroutineScope = CoroutineScope(Dispatchers.IO + newJob())

    private suspend fun seedOld(tokens: AuthTokens) {
        oldStore.edit {
            it[ACCESS_KEY] = tokens.accessToken
            it[REFRESH_KEY] = tokens.refreshToken
            it[USER_ID_KEY] = checkNotNull(tokens.userId)
            it[FEEDBACK_PROMPT_DAY_KEY] = FEEDBACK_PROMPT_DAY
        }
    }

    private suspend fun seedNew(tokens: AuthTokens) {
        withPlainNewFile { store ->
            store.edit {
                it[ACCESS_KEY] = tokens.accessToken
                it[REFRESH_KEY] = tokens.refreshToken
                it[USER_ID_KEY] = checkNotNull(tokens.userId)
            }
        }
    }

    private suspend fun rawNew(): Preferences = withPlainNewFile { it.data.first() }

    private suspend fun <T> withPlainNewFile(block: suspend (DataStore<Preferences>) -> T): T {
        val job = newJob()
        try {
            return block(
                PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { newFile },
            )
        } finally {
            job.cancel()
            job.join()
        }
    }

    private suspend fun oldPrefs(): Preferences = oldStore.data.first()

    private suspend fun assertLegacyTokensCleared() {
        val prefs = oldPrefs()
        assertThat(prefs[ACCESS_KEY]).isNull()
        assertThat(prefs[REFRESH_KEY]).isNull()
        assertThat(prefs[USER_ID_KEY]).isNull()
        assertThat(prefs[FEEDBACK_PROMPT_DAY_KEY]).isEqualTo(FEEDBACK_PROMPT_DAY)
    }

    private suspend fun AuthTokenStore.firstFailure(): Throwable? =
        runCatching { session.first() }.exceptionOrNull()

    private class FlakyDataStore(private val delegate: DataStore<Preferences>) : DataStore<Preferences> {
        @Volatile var failReads = false
        @Volatile var failWrites = false
        val writes = AtomicInteger()

        override val data: Flow<Preferences> = flow {
            if (failReads) throw IOException("old file unreadable")
            emitAll(delegate.data)
        }

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            writes.incrementAndGet()
            if (failWrites) throw IOException("old file write interrupted")
            return delegate.updateData(transform)
        }
    }
}
