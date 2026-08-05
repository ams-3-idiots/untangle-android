package com.untangle.core.datastore.user

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
 * [UserPreferencesDataSource] 계약 — 네 키가 계정 수명을 공유하므로 **강등 방향**과 **clear 범위**가
 * 곧 온보딩·인사말·Revisit 의 동작이다. 왕복은 파일 기반 실 [DataStore] 로, 읽기 실패만
 * [ScriptedDataStore] 로 주입한다. 저장 키는 wire 이름을 고정하려고 의도적으로 복제한다.
 */
class UserPreferencesDataSourceTest {

    private companion object {
        val USER_NAME = stringPreferencesKey("userName")
        val SUGGESTED_NAME = stringPreferencesKey("suggestedName")
        val ONBOARDING_CHAT_DONE = booleanPreferencesKey("onboardingChatDone")
        val LAST_REVISIT_DAY = stringPreferencesKey("lastRevisitDay")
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

    // ---- 이름 ------------------------------------------------------------------------

    @Test
    fun userName_isNullWhenUnset() = runTest {
        assertThat(source.userName.first()).isNull()
    }

    @Test
    fun setUserName_roundTrips() = runTest {
        source.setUserName("beom")

        assertThat(source.userName.first()).isEqualTo("beom")
    }

    /** 공백뿐인 이름은 "이름 없음" — 게이트가 이름 스텝을 건너뛰면 안 된다. */
    @Test
    fun userName_isNullWhenStoredBlank() = runTest {
        dataStore.edit { it[USER_NAME] = "   " }

        assertThat(source.userName.first()).isNull()
    }

    // ---- 이름 제안(프리필) -------------------------------------------------------------

    @Test
    fun setSuggestedName_roundTripsTrimmed() = runTest {
        source.setSuggestedName("  beom  ")

        assertThat(source.suggestedName.first()).isEqualTo("beom")
    }

    /**
     * `null` 은 **키 제거**다. 남으면 직전 계정의 제안이 다음 사용자의 온보딩에 프리필된다 —
     * 로그인 경로가 이름 없이도 항상 이 메서드를 부르는 이유.
     */
    @Test
    fun setSuggestedName_null_removesTheKey() = runTest {
        source.setSuggestedName("beom")
        assertThat(dataStore.data.first()[SUGGESTED_NAME]).isEqualTo("beom")

        source.setSuggestedName(null)

        assertThat(dataStore.data.first()[SUGGESTED_NAME]).isNull()
        assertThat(source.suggestedName.first()).isNull()
    }

    @Test
    fun setSuggestedName_blank_removesTheKey() = runTest {
        source.setSuggestedName("beom")

        source.setSuggestedName("   ")

        assertThat(dataStore.data.first()[SUGGESTED_NAME]).isNull()
    }

    // ---- 온보딩 챗 진입 기록 / Revisit 마커 ---------------------------------------------

    @Test
    fun onboardingChatDone_isFalseWhenUnset() = runTest {
        assertThat(source.onboardingChatDone.first()).isFalse()
    }

    @Test
    fun setOnboardingChatDone_recordsTrue() = runTest {
        source.setOnboardingChatDone()

        assertThat(source.onboardingChatDone.first()).isTrue()
    }

    @Test
    fun lastRevisitDay_roundTrips() = runTest {
        assertThat(source.lastRevisitDay.first()).isNull()

        source.setLastRevisitDay("2026-08-05")

        assertThat(source.lastRevisitDay.first()).isEqualTo("2026-08-05")
    }

    // ---- clear ------------------------------------------------------------------------

    /** 로그아웃은 네 키를 전부 지운다 — 재로그인은 재온보딩 + Revisit 재판정이다. */
    @Test
    fun clear_removesNameSuggestionOnboardingFlagAndRevisitMarker() = runTest {
        source.setUserName("beom")
        source.setSuggestedName("beom-from-google")
        source.setOnboardingChatDone()
        source.setLastRevisitDay("2026-08-05")

        source.clear()

        val prefs = dataStore.data.first()
        assertThat(prefs[USER_NAME]).isNull()
        assertThat(prefs[SUGGESTED_NAME]).isNull()
        assertThat(prefs[ONBOARDING_CHAT_DONE]).isNull()
        assertThat(prefs[LAST_REVISIT_DAY]).isNull()
        assertThat(prefs.asMap()).isEmpty()
    }

    // ---- 읽기 실패 강등 + 관찰 지속 ---------------------------------------------------

    /** 강등 방향: 이름·제안·Revisit 마커는 `null`, 온보딩 플래그는 `false`(안전하게 재온보딩). */
    @Test
    fun readFailure_degradesEachFlowInItsOwnSafeDirection() = runTest {
        val failing = { ScriptedDataStore(listOf(failingRead(), hangingRead())) }

        UserPreferencesDataSource(failing()).userName.test(timeout = 5.seconds) {
            assertThat(awaitItem()).isNull()
            cancelAndIgnoreRemainingEvents()
        }
        UserPreferencesDataSource(failing()).suggestedName.test(timeout = 5.seconds) {
            assertThat(awaitItem()).isNull()
            cancelAndIgnoreRemainingEvents()
        }
        UserPreferencesDataSource(failing()).onboardingChatDone.test(timeout = 5.seconds) {
            assertThat(awaitItem()).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
        UserPreferencesDataSource(failing()).lastRevisitDay.test(timeout = 5.seconds) {
            assertThat(awaitItem()).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    /** 읽기가 한 번 실패해도 이후 쓰기(로그아웃 clear 포함)가 관찰된다. */
    @Test
    fun readFailure_isNotTerminal_laterWritesStillArrive() = runTest {
        val store = ScriptedDataStore(
            listOf(
                flow { throw IOException("read failed") },
                flow {
                    emit(preferencesOf(USER_NAME to "beom"))
                    emit(preferencesOf())
                    awaitCancellation()
                },
            ),
        )

        UserPreferencesDataSource(store).userName.test(timeout = 5.seconds) {
            assertThat(awaitItem()).isNull() // 강등
            assertThat(awaitItem()).isEqualTo("beom")
            assertThat(awaitItem()).isNull() // clear
            cancelAndIgnoreRemainingEvents()
        }
    }
}
