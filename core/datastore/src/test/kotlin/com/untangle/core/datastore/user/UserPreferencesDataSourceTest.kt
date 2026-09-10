package com.untangle.core.datastore.user

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.logicalTodayKey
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

/** 저장 키는 wire 이름을 고정하려고 의도적으로 복제한다(바뀌면 기존 설치의 값이 조용히 사라진다). */
class UserPreferencesDataSourceTest {

    private companion object {
        val ACCESS_TOKEN = stringPreferencesKey("accessToken")
        val REFRESH_TOKEN = stringPreferencesKey("refreshToken")
        val USER_ID = stringPreferencesKey("userId")
        val USER_NAME = stringPreferencesKey("userName")
        val ONBOARDING_CHAT_DONE = booleanPreferencesKey("onboardingChatDone")
        val LAST_REVISIT_DAY = stringPreferencesKey("lastRevisitDay")
        val FEEDBACK_PROMPT_DAY = stringPreferencesKey("feedbackPromptDay")
        val FEEDBACK_PROMPT_CLOSED = booleanPreferencesKey("feedbackPromptClosed")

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
    fun session_isNullWhenNothingIsStored() = runTest {
        assertThat(source.session.first()).isNull()
    }

    @Test
    fun updateSession_thenSession_roundTripsEveryField() = runTest {
        source.updateSession(SESSION)

        assertThat(source.session.first()).isEqualTo(SESSION)
    }

    @Test
    fun session_isNullWhenEitherTokenIsMissingOrBlank() = runTest {
        dataStore.edit { it[ACCESS_TOKEN] = "access-1" }
        assertThat(source.session.first()).isNull()

        dataStore.edit {
            it.remove(ACCESS_TOKEN)
            it[REFRESH_TOKEN] = "refresh-1"
        }
        assertThat(source.session.first()).isNull()

        dataStore.edit { it[ACCESS_TOKEN] = "   " }
        assertThat(source.session.first()).isNull()
    }

    /** Preferences 는 null 을 담지 못한다 — 부재는 **키 제거**로만 표현된다. */
    @Test
    fun updateSession_withNullUserId_removesTheStoredUserId() = runTest {
        source.updateSession(SESSION)
        assertThat(dataStore.data.first()[USER_ID]).isEqualTo("user-1")

        source.updateSession(SESSION.copy(accessToken = "access-2", userId = null))

        assertThat(dataStore.data.first()[USER_ID]).isNull()
        assertThat(source.session.first()?.userId).isNull()
    }

    /** 토큰만 지운다 — 이름을 세우기 전 온보딩 이탈이 계정 데이터까지 날리면 안 된다. */
    @Test
    fun clearSession_removesTokensAndUserIdButKeepsAccountData() = runTest {
        source.updateSession(SESSION)
        source.setUserName("beom")

        source.clearSession()

        val prefs = dataStore.data.first()
        assertThat(prefs[ACCESS_TOKEN]).isNull()
        assertThat(prefs[REFRESH_TOKEN]).isNull()
        assertThat(prefs[USER_ID]).isNull()
        assertThat(prefs[USER_NAME]).isEqualTo("beom")
        assertThat(source.session.first()).isNull()
    }

    /** 무관한 키 쓰기가 세션 관찰자를 깨우면 콜드스타트 우회 판정·계측 신원이 매번 다시 돈다. */
    @Test
    fun session_doesNotReEmitWhenAnUnrelatedKeyChanges() = runTest {
        source.updateSession(SESSION)

        source.session.test(timeout = 5.seconds) {
            assertThat(awaitItem()).isEqualTo(SESSION)

            source.setUserName("beom")
            source.setLastRevisitDay("2026-08-05")
            expectNoEvents()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun userName_isNullWhenUnset() = runTest {
        assertThat(source.userName.first()).isNull()
    }

    @Test
    fun setUserName_roundTrips() = runTest {
        source.setUserName("beom")

        assertThat(source.userName.first()).isEqualTo("beom")
    }

    @Test
    fun userName_isNullWhenStoredBlank() = runTest {
        dataStore.edit { it[USER_NAME] = "   " }

        assertThat(source.userName.first()).isNull()
    }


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
    fun setOnboardingChatDone_stampsLogicalDay() = runTest {
        assertThat(source.onboardingChatDoneDay.first()).isNull()

        source.setOnboardingChatDone()

        assertThat(source.onboardingChatDoneDay.first()).isEqualTo(logicalTodayKey())
    }

    @Test
    fun lastRevisitDay_roundTrips() = runTest {
        assertThat(source.lastRevisitDay.first()).isNull()

        source.setLastRevisitDay("2026-08-05")

        assertThat(source.lastRevisitDay.first()).isEqualTo("2026-08-05")
    }


    @Test
    fun feedbackPromptDay_roundTrips() = runTest {
        assertThat(source.feedbackPromptDay.first()).isNull()

        source.setFeedbackPromptDay("2026-08-05")

        assertThat(source.feedbackPromptDay.first()).isEqualTo("2026-08-05")
    }

    @Test
    fun feedbackPromptClosed_isFalseWhenUnset() = runTest {
        assertThat(source.feedbackPromptClosed.first()).isFalse()
    }

    @Test
    fun setFeedbackPromptClosed_recordsTrue() = runTest {
        source.setFeedbackPromptClosed()

        assertThat(source.feedbackPromptClosed.first()).isTrue()
    }


    /** 로그아웃이 계정 수명을 공유하는 키를 **하나도 남기지 않는다** — 남으면 다음 사용자가 물려받는다. */
    @Test
    fun clear_removesTokensNameAndOnboardingFlag() = runTest {
        source.updateSession(SESSION)
        source.setUserName("beom")
        source.setOnboardingChatDone()
        source.setLastRevisitDay("2026-08-05")
        source.setFeedbackPromptDay("2026-08-05")
        source.setFeedbackPromptClosed()

        source.clear()

        val prefs = dataStore.data.first()
        assertThat(prefs[ACCESS_TOKEN]).isNull()
        assertThat(prefs[REFRESH_TOKEN]).isNull()
        assertThat(prefs[USER_ID]).isNull()
        assertThat(prefs[USER_NAME]).isNull()
        assertThat(prefs[ONBOARDING_CHAT_DONE]).isNull()
        assertThat(source.onboardingChatDoneDay.first()).isNull()
        assertThat(source.feedbackPromptDay.first()).isNull()
        assertThat(source.feedbackPromptClosed.first()).isFalse()
    }

    /**
     * 회고 마커는 "이 기기에서 오늘 이미 보여줬다"는 뜻이고 되짚는 대상(Room 할 일)은 로그아웃을
     * 살아남는다 — 마커만 지우면 재로그인마다 같은 아침 회고가 다시 재생된다(실기기 실측).
     */
    @Test
    fun clear_keepsTheRevisitMarker() = runTest {
        source.setLastRevisitDay("2026-08-05")
        source.setUserName("beom")

        source.clear()

        assertThat(dataStore.data.first()[LAST_REVISIT_DAY]).isEqualTo("2026-08-05")
        assertThat(source.lastRevisitDay.first()).isEqualTo("2026-08-05")
    }


    @Test
    fun readFailure_degradesEachFlowInItsOwnSafeDirection() = runTest {
        val failing = { ScriptedDataStore(listOf(failingRead(), hangingRead())) }

        UserPreferencesDataSource(failing()).userName.test(timeout = 5.seconds) {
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
        UserPreferencesDataSource(failing()).session.test(timeout = 5.seconds) {
            assertThat(awaitItem()).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    /** 관찰이 끊기면 로그아웃이 파일만 비우고 인메모리 토큰과 게이트는 그대로 남는다. */
    @Test
    fun sessionReadFailure_isNotTerminal_laterWritesStillArrive() = runTest {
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
                    emit(loggedIn)
                    emit(emptyPreferences())
                    awaitCancellation()
                },
            ),
        )

        UserPreferencesDataSource(store).session.test(timeout = 5.seconds) {
            assertThat(awaitItem()?.accessToken).isEqualTo("access-1")
            assertThat(awaitItem()).isNull() // 강등
            assertThat(awaitItem()?.accessToken).isEqualTo("access-1") // 재로그인
            assertThat(awaitItem()).isNull() // 로그아웃 clear 가 도착한다
            cancelAndIgnoreRemainingEvents()
        }
    }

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
