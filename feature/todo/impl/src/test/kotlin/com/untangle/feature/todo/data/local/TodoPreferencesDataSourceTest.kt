package com.untangle.feature.todo.data.local

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** 저장 키는 wire 이름을 고정하려고 의도적으로 복제한다(바뀌면 기존 설치의 값이 조용히 사라진다). */
class TodoPreferencesDataSourceTest {

    private companion object {
        val FEEDBACK_PROMPT_DAY = stringPreferencesKey("feedbackPromptDay")
        val FEEDBACK_PROMPT_CLOSED = booleanPreferencesKey("feedbackPromptClosed")
        val TODO_DONE_HIDDEN = booleanPreferencesKey("todoDoneHidden")
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var source: TodoPreferencesDataSource

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "todo.preferences_pb")
        }
        source = TodoPreferencesDataSource(dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun `키가 없으면 기본값이다`() = runTest {
        assertThat(source.feedbackPromptDay.first()).isNull()
        assertThat(source.feedbackPromptClosed.first()).isFalse()
        assertThat(source.doneHidden.first()).isFalse()
    }

    @Test
    fun `요청 시트 날짜는 wire 키로 저장된다`() = runTest {
        source.setFeedbackPromptDay("2026-08-05")

        assertThat(source.feedbackPromptDay.first()).isEqualTo("2026-08-05")
        assertThat(dataStore.data.first()[FEEDBACK_PROMPT_DAY]).isEqualTo("2026-08-05")
    }

    @Test
    fun `요청 종결 마커는 wire 키로 true가 저장된다`() = runTest {
        source.setFeedbackPromptClosed()

        assertThat(source.feedbackPromptClosed.first()).isTrue()
        assertThat(dataStore.data.first()[FEEDBACK_PROMPT_CLOSED]).isTrue()
    }

    @Test
    fun `완료 숨김은 wire 키로 양방향 저장된다`() = runTest {
        source.setDoneHidden(true)
        assertThat(source.doneHidden.first()).isTrue()
        assertThat(dataStore.data.first()[TODO_DONE_HIDDEN]).isTrue()

        source.setDoneHidden(false)
        assertThat(source.doneHidden.first()).isFalse()
    }

    @Test
    fun `clear는 모든 키를 비운다`() = runTest {
        source.setFeedbackPromptDay("2026-08-05")
        source.setFeedbackPromptClosed()
        source.setDoneHidden(true)

        source.clear()

        assertThat(dataStore.data.first().asMap()).isEmpty()
        assertThat(source.feedbackPromptDay.first()).isNull()
        assertThat(source.feedbackPromptClosed.first()).isFalse()
        assertThat(source.doneHidden.first()).isFalse()
    }

    @Test
    fun `clear는 쓰기 실패를 호출자에게 전달한다`() = runTest {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>(), any()) } returns 0
        val failing: DataStore<Preferences> = mockk {
            every { data } returns emptyFlow()
            coEvery { updateData(any()) } throws IOException("disk")
        }

        try {
            assertThat(runCatching { TodoPreferencesDataSource(failing).clear() }.isFailure).isTrue()
        } finally {
            unmockkStatic(Log::class)
        }
    }

    @Test
    fun `읽기 실패는 피드백 종결 마커를 false로 강등하고 이후 저장된 값이 도착한다`() = runTest {
        val store = failingOnceThen(preferencesOf(FEEDBACK_PROMPT_CLOSED to true))

        assertThat(TodoPreferencesDataSource(store).feedbackPromptClosed.take(2).toList())
            .containsExactly(false, true).inOrder()
    }
}

/** 첫 수집은 읽기 실패, 다음 수집부터 [then]을 내보낸다 — 파일 기반 스토어는 원할 때 읽기를 실패시킬 수 없다. */
private fun failingOnceThen(then: Preferences) = object : DataStore<Preferences> {
    private var attempts = 0

    override val data: Flow<Preferences> = flow {
        if (attempts++ == 0) throw IOException("read failed") else emit(then)
    }

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        error("read-only")
}
