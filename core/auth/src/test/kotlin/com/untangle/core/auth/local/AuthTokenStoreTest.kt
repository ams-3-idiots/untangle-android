package com.untangle.core.auth.local

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthTokens
import com.untangle.core.datastore.user.UserPreferencesDataSource
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** 파일·키 이름은 설치된 기기에 쓰인 wire 문자열이라 본체 상수 대신 리터럴로 복제한다. */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthTokenStoreTest {

    private companion object {
        val ACCESS_KEY = stringPreferencesKey("accessToken")
        val REFRESH_KEY = stringPreferencesKey("refreshToken")
        val USER_ID_KEY = stringPreferencesKey("userId")
        val SESSION_INSTANCE_ID_KEY = stringPreferencesKey("sessionInstanceId")

        val TOKENS = AuthTokens(
            accessToken = "access-1",
            refreshToken = "refresh-1",
            userId = "user-1",
            sessionInstanceId = "session-1",
        )

        val CORRUPT_BYTES = ByteArray(32) { 0xFF.toByte() }
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: AuthTokenStore

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = authDataStore(legacyWithoutSession(), storeScope) {
            File(tempFolder.root, "auth.preferences_pb")
        }
        store = AuthTokenStore(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun `아무것도 쓰지 않았으면 세션이 없다`() = runTest {
        assertThat(store.session.first()).isNull()
    }

    @Test
    fun `쓴 세션을 모든 필드 그대로 읽는다`() = runTest {
        store.write(TOKENS)

        assertThat(store.session.first()).isEqualTo(TOKENS)
    }

    @Test
    fun `옛 파일에 세션 식별자 키가 없어도 토큰 세션을 읽는다`() = runTest {
        dataStore.edit {
            it[ACCESS_KEY] = "access-1"
            it[REFRESH_KEY] = "refresh-1"
            it[USER_ID_KEY] = "user-1"
        }

        assertThat(store.session.first()).isEqualTo(TOKENS.copy(sessionInstanceId = null))
    }

    @Test
    fun `두 토큰 중 하나라도 없거나 blank면 세션이 없다`() = runTest {
        dataStore.edit { it[ACCESS_KEY] = "access-1" }
        assertThat(store.session.first()).isNull()

        dataStore.edit {
            it.clear()
            it[REFRESH_KEY] = "refresh-1"
        }
        assertThat(store.session.first()).isNull()

        dataStore.edit {
            it[ACCESS_KEY] = "   "
            it[REFRESH_KEY] = "refresh-1"
        }
        assertThat(store.session.first()).isNull()

        dataStore.edit {
            it[ACCESS_KEY] = "access-1"
            it[REFRESH_KEY] = ""
        }
        assertThat(store.session.first()).isNull()
    }

    @Test
    fun `userId가 null인 세션을 쓰면 이전 userId 키가 지워진다`() = runTest {
        store.write(TOKENS)

        store.write(TOKENS.copy(userId = null))

        assertThat(store.session.first()?.userId).isNull()
        assertThat(dataStore.data.first()[USER_ID_KEY]).isNull()
    }

    @Test
    fun `onlyIf는 큐에서 차례가 온 뒤 변환 안에서 평가된다`() = runTest {
        store.write(TOKENS)
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val blocker = launch {
            dataStore.edit {
                entered.complete(Unit)
                gate.await()
            }
        }
        entered.await()
        var wanted = true
        val queued = launch {
            store.write(TOKENS.copy(accessToken = "access-2", refreshToken = "refresh-2")) { wanted }
        }
        // 막는 edit 뒤 큐에 들어간 뒤에야 조건을 뒤집는다 — 호출 시점에 평가하면 true로 통과해 쓴다.
        runCurrent()
        wanted = false
        gate.complete(Unit)
        joinAll(blocker, queued)

        assertThat(store.session.first()).isEqualTo(TOKENS)
    }

    @Test
    fun `clear 뒤에는 세션이 없고 토큰 키가 하나도 남지 않는다`() = runTest {
        store.write(TOKENS)

        store.clear()

        assertThat(store.session.first()).isNull()
        assertThat(dataStore.data.first().asMap()).isEmpty()
    }

    @Test
    fun `읽기 에러는 세션 없음으로 접히지 않고 예외로 전파된다`() = runTest {
        val unreadable = object : DataStore<Preferences> {
            override val data = flow<Preferences> { throw IOException("read failed") }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                error("read-only")
        }

        val thrown = runCatching { AuthTokenStore(unreadable).session.first() }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(IOException::class.java)
    }

    @Test
    fun `손상된 파일은 빈 값으로 교체되어 세션 없음이 되고 이후 쓰기가 된다`() = runTest {
        val corrupt = File(tempFolder.root, "corrupt.preferences_pb")
        corrupt.writeBytes(CORRUPT_BYTES)
        val corruptScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val corruptStore = AuthTokenStore(authDataStore(legacyWithoutSession(), corruptScope) { corrupt })

            assertThat(corruptStore.session.first()).isNull()

            corruptStore.write(TOKENS)
            assertThat(corruptStore.session.first()).isEqualTo(TOKENS)
        } finally {
            corruptScope.cancel()
        }
    }

    @Test
    fun `진짜 손상 바이트에서 온 손상은 빈 값으로 교체된다`() = runTest {
        val corruption = corruptionFrom(Buffer().write(CORRUPT_BYTES))

        assertThat(corruption.cause?.cause).isNull()
        assertThat(authCorruptionHandler().handleCorruption(corruption)).isEqualTo(emptyPreferences())
    }

    @Test
    fun `파싱 도중 스트림이 던진 I-O 에러에서 온 손상은 비우지 않고 다시 던진다`() = runTest {
        val ioError = IOException("disk read failed")
        val corruption = corruptionFrom(failingAfterPrefixOf(validBytes(), ioError))

        assertThat(corruption.cause?.cause).isSameInstanceAs(ioError)
        val thrown = runCatching { authCorruptionHandler().handleCorruption(corruption) }.exceptionOrNull()
        assertThat(thrown).isSameInstanceAs(corruption)
    }

    @Test
    fun `파일 이름은 설치된 기기에 쓰인 문자열이다`() {
        assertThat(AUTH_FILE_NAME).isEqualTo("untangle_auth")
    }

    @Test
    fun `쓴 값은 원시 키 리터럴로 읽힌다`() = runTest {
        store.write(TOKENS)

        val raw = dataStore.data.first()
        assertThat(raw[ACCESS_KEY]).isEqualTo("access-1")
        assertThat(raw[REFRESH_KEY]).isEqualTo("refresh-1")
        assertThat(raw[USER_ID_KEY]).isEqualTo("user-1")
        assertThat(raw[SESSION_INSTANCE_ID_KEY]).isEqualTo("session-1")
    }

    @Test
    fun `원시 키 리터럴로 시드한 값이 세션으로 읽힌다`() = runTest {
        dataStore.edit {
            it[ACCESS_KEY] = "access-1"
            it[REFRESH_KEY] = "refresh-1"
            it[USER_ID_KEY] = "user-1"
            it[SESSION_INSTANCE_ID_KEY] = "session-1"
        }

        assertThat(store.session.first()).isEqualTo(TOKENS)
    }

    private suspend fun validBytes(): ByteArray {
        val sink = Buffer()
        PreferencesSerializer.writeTo(preferencesOf(ACCESS_KEY to "a".repeat(64)), sink)
        return sink.readByteArray()
    }

    private fun failingAfterPrefixOf(bytes: ByteArray, error: IOException): BufferedSource =
        object : Source {
            private var served = false

            override fun read(sink: Buffer, byteCount: Long): Long {
                if (served) throw error
                served = true
                sink.write(bytes, 0, bytes.size / 2)
                return (bytes.size / 2).toLong()
            }

            override fun timeout() = Timeout.NONE

            override fun close() = Unit
        }.buffer()

    private suspend fun corruptionFrom(source: BufferedSource): CorruptionException =
        runCatching { PreferencesSerializer.readFrom(source) }.exceptionOrNull() as CorruptionException

    private fun legacyWithoutSession(): UserPreferencesDataSource = mockk {
        coEvery { legacySession() } returns null
    }
}
