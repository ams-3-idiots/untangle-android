package com.untangle.core.datastore.user

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.ScriptedDataStore
import com.untangle.core.datastore.failingRead
import com.untangle.core.datastore.hangingRead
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
import kotlin.time.Duration.Companion.seconds

/** 저장 키는 wire 이름을 고정하려고 의도적으로 복제한다(바뀌면 기존 설치의 값이 조용히 사라진다). */
class UserPreferencesDataSourceTest {

    private companion object {
        val ACCESS_TOKEN = stringPreferencesKey("accessToken")
        val REFRESH_TOKEN = stringPreferencesKey("refreshToken")
        val USER_ID = stringPreferencesKey("userId")
        val FEEDBACK_PROMPT_DAY = stringPreferencesKey("feedbackPromptDay")
        val FEEDBACK_PROMPT_CLOSED = booleanPreferencesKey("feedbackPromptClosed")
        val PLAN_ANYTIME_COLLAPSED = booleanPreferencesKey("planAnytimeCollapsed")
        val TODO_DONE_HIDDEN = booleanPreferencesKey("todoDoneHidden")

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

    @Test
    fun planAnytimeCollapsed_roundTripsUnderItsWireKey() = runTest {
        assertThat(source.planAnytimeCollapsed.first()).isFalse()

        source.setPlanAnytimeCollapsed(true)
        assertThat(source.planAnytimeCollapsed.first()).isTrue()
        assertThat(dataStore.data.first()[PLAN_ANYTIME_COLLAPSED]).isTrue()

        source.setPlanAnytimeCollapsed(false)
        assertThat(source.planAnytimeCollapsed.first()).isFalse()
    }

    @Test
    fun todoDoneHidden_roundTripsUnderItsWireKey() = runTest {
        assertThat(source.todoDoneHidden.first()).isFalse()

        source.setTodoDoneHidden(true)
        assertThat(source.todoDoneHidden.first()).isTrue()
        assertThat(dataStore.data.first()[TODO_DONE_HIDDEN]).isTrue()

        source.setTodoDoneHidden(false)
        assertThat(source.todoDoneHidden.first()).isFalse()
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
        source.setFeedbackPromptDay("2026-08-05")
        source.setFeedbackPromptClosed()
        source.setPlanAnytimeCollapsed(true)
        source.setTodoDoneHidden(true)
        source.markTaskSyncSuccess(accountId = "user-1", at = "2026-10-05T00:00:00.000Z")

        source.clearLegacySession()

        val prefs = dataStore.data.first()
        assertThat(prefs[ACCESS_TOKEN]).isNull()
        assertThat(prefs[REFRESH_TOKEN]).isNull()
        assertThat(prefs[USER_ID]).isNull()
        assertThat(prefs[FEEDBACK_PROMPT_DAY]).isEqualTo("2026-08-05")
        assertThat(prefs[FEEDBACK_PROMPT_CLOSED]).isTrue()
        assertThat(prefs[PLAN_ANYTIME_COLLAPSED]).isTrue()
        assertThat(prefs[TODO_DONE_HIDDEN]).isTrue()
        assertThat(source.lastSyncedAccountId.first()).isEqualTo("user-1")
        assertThat(source.lastSyncSuccessAt.first()).isEqualTo("2026-10-05T00:00:00.000Z")
    }

    @Test
    fun clearPlanAnytimeCollapsed_removesOnlyThatKey() = runTest {
        source.setPlanAnytimeCollapsed(true)
        source.setFeedbackPromptDay("2026-08-05")

        source.clearPlanAnytimeCollapsed()

        assertThat(dataStore.data.first()[PLAN_ANYTIME_COLLAPSED]).isNull()
        assertThat(source.feedbackPromptDay.first()).isEqualTo("2026-08-05")
    }

    @Test
    fun clearTodoDoneHidden_removesOnlyThatKey() = runTest {
        source.setTodoDoneHidden(true)
        source.setFeedbackPromptDay("2026-08-05")

        source.clearTodoDoneHidden()

        assertThat(dataStore.data.first()[TODO_DONE_HIDDEN]).isNull()
        assertThat(source.feedbackPromptDay.first()).isEqualTo("2026-08-05")
    }

    @Test
    fun readFailure_degradesFeedbackPromptClosedToFalse() = runTest {
        UserPreferencesDataSource(ScriptedDataStore(listOf(failingRead(), hangingRead())))
            .feedbackPromptClosed.test(timeout = 5.seconds) {
                assertThat(awaitItem()).isFalse()
                cancelAndIgnoreRemainingEvents()
            }
    }
}
