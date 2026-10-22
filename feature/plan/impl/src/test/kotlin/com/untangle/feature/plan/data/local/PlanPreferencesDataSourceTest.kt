package com.untangle.feature.plan.data.local

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.untangle.feature.plan.domain.model.PlanListSection
import com.untangle.feature.plan.domain.model.PlanViewMode
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** 저장 키는 wire 이름을 고정하려고 의도적으로 복제한다(바뀌면 기존 설치의 값이 조용히 사라진다). */
class PlanPreferencesDataSourceTest {

    private companion object {
        val PLAN_ANYTIME_COLLAPSED = booleanPreferencesKey("planAnytimeCollapsed")
        val PLAN_VIEW_MODE = stringPreferencesKey("planViewMode")
        val PLAN_LIST_ANYTIME_COLLAPSED = booleanPreferencesKey("planListAnytimeCollapsed")
        val PLAN_LIST_PLANNED_COLLAPSED = booleanPreferencesKey("planListPlannedCollapsed")
        val PLAN_LIST_DONE_COLLAPSED = booleanPreferencesKey("planListDoneCollapsed")
        val PLAN_EXPANDED_TASK_IDS = stringSetPreferencesKey("planExpandedTaskIds")
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var source: PlanPreferencesDataSource

    @Before
    fun setUp() {
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        openStore()
    }

    private fun openStore() {
        dataStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "plan.preferences_pb")
        }
        source = PlanPreferencesDataSource(dataStore)
    }

    // 같은 파일을 새 DataStore로 다시 연다 — 프로세스를 다시 시작한 것과 같다.
    private suspend fun restart() {
        storeScope.coroutineContext.job.cancelAndJoin()
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        openStore()
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun `키가 없으면 펼쳐진 상태다`() = runTest {
        assertThat(source.anytimeCollapsed.first()).isFalse()
    }

    @Test
    fun `접힘 상태는 wire 키로 양방향 저장된다`() = runTest {
        source.setAnytimeCollapsed(true)
        assertThat(source.anytimeCollapsed.first()).isTrue()
        assertThat(dataStore.data.first()[PLAN_ANYTIME_COLLAPSED]).isTrue()

        source.setAnytimeCollapsed(false)
        assertThat(source.anytimeCollapsed.first()).isFalse()
    }

    @Test
    fun `저장된 값이 없으면 보기는 캘린더이고 완료됨만 접혔고 펼친 카드는 없다`() = runTest {
        assertThat(source.viewMode.first()).isEqualTo(PlanViewMode.CALENDAR)
        assertThat(source.collapsedListSections.first()).containsExactly(PlanListSection.DONE)
        assertThat(source.expandedTaskIds.first()).isEmpty()
    }

    @Test
    fun `보기를 목록으로 저장하면 다시 시작해도 목록이 읽힌다`() = runTest {
        source.setViewMode(PlanViewMode.LIST)

        restart()

        assertThat(source.viewMode.first()).isEqualTo(PlanViewMode.LIST)
        assertThat(dataStore.data.first()[PLAN_VIEW_MODE]).isEqualTo("list")

        source.setViewMode(PlanViewMode.CALENDAR)
        assertThat(source.viewMode.first()).isEqualTo(PlanViewMode.CALENDAR)
        assertThat(dataStore.data.first()[PLAN_VIEW_MODE]).isEqualTo("calendar")
    }

    @Test
    fun `모르는 보기 값은 캘린더로 읽는다`() = runTest {
        dataStore.edit { it[PLAN_VIEW_MODE] = "board" }

        assertThat(source.viewMode.first()).isEqualTo(PlanViewMode.CALENDAR)
    }

    @Test
    fun `섹션 접힘 뒤집기는 기본값에서 뒤집어 섹션마다 wire 키로 저장되고 다시 시작해도 남는다`() = runTest {
        source.toggleListSectionCollapsed(PlanListSection.ANYTIME)
        source.toggleListSectionCollapsed(PlanListSection.DONE)

        restart()

        assertThat(source.collapsedListSections.first()).containsExactly(PlanListSection.ANYTIME)
        val prefs = dataStore.data.first()
        assertThat(prefs[PLAN_LIST_ANYTIME_COLLAPSED]).isTrue()
        assertThat(prefs[PLAN_LIST_PLANNED_COLLAPSED]).isNull()
        assertThat(prefs[PLAN_LIST_DONE_COLLAPSED]).isFalse()

        source.toggleListSectionCollapsed(PlanListSection.PLANNED)
        assertThat(source.collapsedListSections.first())
            .containsExactly(PlanListSection.ANYTIME, PlanListSection.PLANNED)
    }

    @Test
    fun `같은 섹션과 같은 카드를 두 번 뒤집으면 원래 값으로 돌아온다`() = runTest {
        source.toggleListSectionCollapsed(PlanListSection.DONE)
        source.toggleListSectionCollapsed(PlanListSection.DONE)
        source.toggleTaskExpanded("a")
        source.toggleTaskExpanded("a")

        assertThat(source.collapsedListSections.first()).containsExactly(PlanListSection.DONE)
        assertThat(source.expandedTaskIds.first()).isEmpty()
    }

    @Test
    fun `목록 아무 때나 섹션 접힘과 언제든지 줄 접힘은 서로의 값을 바꾸지 않는다`() = runTest {
        source.toggleListSectionCollapsed(PlanListSection.ANYTIME)

        assertThat(source.anytimeCollapsed.first()).isFalse()
        assertThat(dataStore.data.first()[PLAN_ANYTIME_COLLAPSED]).isNull()

        source.setAnytimeCollapsed(true)
        source.toggleListSectionCollapsed(PlanListSection.ANYTIME)

        assertThat(source.anytimeCollapsed.first()).isTrue()

        source.setAnytimeCollapsed(false)

        assertThat(source.collapsedListSections.first()).doesNotContain(PlanListSection.ANYTIME)
        assertThat(dataStore.data.first()[PLAN_LIST_ANYTIME_COLLAPSED]).isFalse()
    }

    @Test
    fun `펼친 카드 id는 문자열 집합 하나로 더하고 빼며 다시 시작해도 남는다`() = runTest {
        source.toggleTaskExpanded("a")
        source.toggleTaskExpanded("b")

        restart()

        assertThat(source.expandedTaskIds.first()).containsExactly("a", "b")
        assertThat(dataStore.data.first()[PLAN_EXPANDED_TASK_IDS]).containsExactly("a", "b")

        source.toggleTaskExpanded("a")

        assertThat(source.expandedTaskIds.first()).containsExactly("b")
    }

    @Test
    fun `마지막 id를 빼면 키를 지운다`() = runTest {
        source.toggleTaskExpanded("a")

        source.toggleTaskExpanded("a")

        assertThat(dataStore.data.first().asMap()).isEmpty()
    }

    @Test
    fun `id 빼기는 준 id만 빼고 다른 펼친 id는 남긴다`() = runTest {
        source.toggleTaskExpanded("a")
        source.toggleTaskExpanded("b")
        source.toggleTaskExpanded("c")

        source.removeExpandedTaskIds(setOf("a", "c", "missing"))

        assertThat(source.expandedTaskIds.first()).containsExactly("b")
    }

    @Test
    fun `비워진 파일에는 id 빼기가 아무것도 쓰지 않는다`() = runTest {
        source.toggleTaskExpanded("a")
        source.clear()

        source.removeExpandedTaskIds(setOf("a"))

        assertThat(dataStore.data.first().asMap()).isEmpty()
    }

    @Test
    fun `clear는 모든 키를 비운다`() = runTest {
        source.setAnytimeCollapsed(true)
        source.setViewMode(PlanViewMode.LIST)
        PlanListSection.entries.forEach { source.toggleListSectionCollapsed(it) }
        source.toggleTaskExpanded("a")

        source.clear()

        assertThat(dataStore.data.first().asMap()).isEmpty()
        assertThat(source.anytimeCollapsed.first()).isFalse()
        assertThat(source.viewMode.first()).isEqualTo(PlanViewMode.CALENDAR)
        assertThat(source.collapsedListSections.first()).containsExactly(PlanListSection.DONE)
        assertThat(source.expandedTaskIds.first()).isEmpty()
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
            assertThat(runCatching { PlanPreferencesDataSource(failing).clear() }.isFailure).isTrue()
        } finally {
            unmockkStatic(Log::class)
        }
    }
}
