package com.untangle.core.datastore.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.ScriptedDataStore
import com.untangle.core.datastore.failingRead
import com.untangle.core.datastore.hangingRead
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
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
import kotlin.time.Duration.Companion.seconds

/**
 * [SessionPreferencesDataSource] 계약 — 세션 존재 여부의 단일 진실 공급원이라 오독의 대가가 크다.
 *
 * 파일 기반 실 [DataStore] 로 왕복을 검증하고(직렬화·키 이름까지 함께 고정), 읽기 실패만
 * [ScriptedDataStore] 로 주입한다. 저장 키는 아래에 **의도적으로 복제**해 둔다 — datasource 안의
 * 키가 바뀌면 기존 설치의 세션이 조용히 사라지므로 wire 이름 자체가 계약이다.
 */
class SessionPreferencesDataSourceTest {

    private companion object {
        val ACCESS_TOKEN = stringPreferencesKey("accessToken")
        val REFRESH_TOKEN = stringPreferencesKey("refreshToken")
        val EXPIRES_AT = longPreferencesKey("expiresAt")
        val USER_ID = stringPreferencesKey("userId")

        val SESSION = StoredSession(
            accessToken = "access-1",
            refreshToken = "refresh-1",
            expiresAtEpochSec = 1_800L,
            userId = "user-1",
        )
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var source: SessionPreferencesDataSource

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "session.preferences_pb")
        }
        source = SessionPreferencesDataSource(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    // ---- 저장/읽기 왕복 --------------------------------------------------------------

    @Test
    fun session_isNullWhenNothingIsStored() = runTest {
        assertThat(source.session.first()).isNull()
    }

    @Test
    fun update_thenSession_roundTripsEveryField() = runTest {
        source.update(SESSION)

        assertThat(source.session.first()).isEqualTo(SESSION)
    }

    @Test
    fun update_withoutUserId_stillYieldsASession() = runTest {
        source.update(SESSION.copy(userId = null))

        assertThat(source.session.first()?.userId).isNull()
        assertThat(source.session.first()?.accessToken).isEqualTo("access-1")
    }

    // ---- 반쯤 쓰인 스토어는 세션이 아니다 ---------------------------------------------

    /** access 만 있으면 갱신 수단이 없다 — 세션으로 읽으면 첫 401 에서 갇힌다. */
    @Test
    fun session_isNullWhenRefreshTokenIsMissing() = runTest {
        dataStore.edit { it[ACCESS_TOKEN] = "access-1" }

        assertThat(source.session.first()).isNull()
    }

    /** refresh 만 있으면 붙일 bearer 가 없다. */
    @Test
    fun session_isNullWhenAccessTokenIsMissing() = runTest {
        dataStore.edit { it[REFRESH_TOKEN] = "refresh-1" }

        assertThat(source.session.first()).isNull()
    }

    /** 빈 문자열도 "없음"이다 — 빈 bearer 를 단 요청은 401 로만 돌아온다. */
    @Test
    fun session_isNullWhenEitherTokenIsBlank() = runTest {
        dataStore.edit {
            it[ACCESS_TOKEN] = "   "
            it[REFRESH_TOKEN] = "refresh-1"
        }
        assertThat(source.session.first()).isNull()

        dataStore.edit {
            it[ACCESS_TOKEN] = "access-1"
            it[REFRESH_TOKEN] = ""
        }
        assertThat(source.session.first()).isNull()
    }

    // ---- userId 수명(계측 식별자) -----------------------------------------------------

    /** Preferences 는 null 을 담지 못한다 — 부재는 **키 제거**로만 표현된다. */
    @Test
    fun update_withNullUserId_removesTheStoredUserId() = runTest {
        source.update(SESSION)
        assertThat(dataStore.data.first()[USER_ID]).isEqualTo("user-1")

        source.update(SESSION.copy(accessToken = "access-2", userId = null))

        assertThat(dataStore.data.first()[USER_ID]).isNull()
        assertThat(source.session.first()?.userId).isNull()
    }

    /** 로그아웃은 네 키를 **모두** 지운다. userId 가 남으면 다음 사용자의 이벤트가 이전 사용자에게 붙는다. */
    @Test
    fun clear_removesAllFourKeysIncludingUserId() = runTest {
        source.update(SESSION)

        source.clear()

        val prefs = dataStore.data.first()
        assertThat(prefs[ACCESS_TOKEN]).isNull()
        assertThat(prefs[REFRESH_TOKEN]).isNull()
        assertThat(prefs[EXPIRES_AT]).isNull()
        assertThat(prefs[USER_ID]).isNull()
        assertThat(prefs.asMap()).isEmpty()
        assertThat(source.session.first()).isNull()
    }

    // ---- 읽기 실패 강등 + 관찰 지속 ---------------------------------------------------

    /**
     * 읽기 [IOException] 은 `null`(= 로그아웃)로 강등된다 — 그리고 **관찰이 끊기지 않는다**.
     * 관찰이 끊기면 로그아웃이 파일만 비우고 인메모리 토큰과 게이트는 그대로 남는다(H3).
     */
    @Test
    fun readFailure_degradesToNull_andKeepsObservingLaterWrites() = runTest {
        val loggedIn = preferencesOf(
            ACCESS_TOKEN to "access-1",
            REFRESH_TOKEN to "refresh-1",
        )
        val store = ScriptedDataStore(
            listOf(
                flow {
                    emit(loggedIn)
                    throw IOException("read failed")
                },
                flow {
                    // 재로그인 → 로그아웃(clear). 실패 뒤에도 둘 다 관찰돼야 한다.
                    emit(loggedIn)
                    emit(emptyPreferences())
                    awaitCancellation()
                },
            ),
        )

        SessionPreferencesDataSource(store).session.test(timeout = 5.seconds) {
            assertThat(awaitItem()?.accessToken).isEqualTo("access-1")
            assertThat(awaitItem()).isNull() // 강등
            assertThat(awaitItem()?.accessToken).isEqualTo("access-1") // 재로그인
            assertThat(awaitItem()).isNull() // 로그아웃 clear 가 도착한다
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun readFailure_onFirstReadDegradesToNull() = runTest {
        val store = ScriptedDataStore(listOf(failingRead(), hangingRead()))

        SessionPreferencesDataSource(store).session.test(timeout = 5.seconds) {
            assertThat(awaitItem()).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
