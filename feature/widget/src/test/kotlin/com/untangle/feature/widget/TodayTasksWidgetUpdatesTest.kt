package com.untangle.feature.widget

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.deeplink.WidgetKind
import com.untangle.feature.widget.data.local.WidgetPreferencesDataSource
import com.untangle.feature.widget.data.repository.WidgetTasksRepository
import com.untangle.feature.widget.presentation.WidgetSurface
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TodayTasksWidgetUpdatesTest {

    // 버퍼가 없으면 `emit` 이 수집을 기다리며 멈춰 테스트가 수집 순서에 얽힌다.
    private val rows = MutableSharedFlow<List<TaskEntity>>(extraBufferCapacity = 8)
    private val taskDao = mockk<TaskDao> {
        every { observeActiveParents(any()) } returns rows
    }
    private val analytics = mockk<AnalyticsHelper>(relaxed = true)

    @Test
    fun start_doesNotObserve_whenNoWidgetIsAttached() = runTest {
        val surface = FakeWidgetSurface()

        updates(surface).start()
        runCurrent()

        // 아무도 보지 않는 갱신에 DB 구독을 쓰지 않는다.
        assertThat(rows.subscriptionCount.value).isEqualTo(0)
        assertThat(surface.updates).isEqualTo(0)
    }

    @Test
    fun start_updatesOnEveryEmission_whenAWidgetIsAttached() = runTest {
        val surface = FakeWidgetSurface(WidgetKind.Today to 1)

        updates(surface).start()
        runCurrent()
        rows.emit(emptyList())
        rows.emit(emptyList())
        runCurrent()

        assertThat(surface.updates).isEqualTo(2)
    }

    @Test
    fun start_observes_whenOnlyANonTodayTaskKindIsAttached() = runTest {
        updates(FakeWidgetSurface(WidgetKind.Inbox to 1)).start()
        runCurrent()

        assertThat(rows.subscriptionCount.value).isEqualTo(1)
    }

    @Test
    fun start_doesNotObserve_whenOnlyShortcutKindsAreAttached() = runTest {
        updates(FakeWidgetSurface(WidgetKind.Add to 2, WidgetKind.Voice to 1)).start()
        runCurrent()

        assertThat(rows.subscriptionCount.value).isEqualTo(0)
    }

    @Test
    fun start_logsNoPlaced_forWidgetsAttachedBeforeTheUpdate() = runTest {
        updates(FakeWidgetSurface(WidgetKind.Today to 1)).start()
        runCurrent()

        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun onFirstAttached_observes_evenAfterStartFoundNoWidget() = runTest {
        val surface = FakeWidgetSurface()
        val updates = updates(surface)

        updates.start()
        runCurrent()
        updates.onFirstAttached(WidgetKind.Today)
        runCurrent()
        rows.emit(emptyList())
        runCurrent()

        assertThat(surface.updates).isEqualTo(1)
    }

    @Test
    fun onFirstAttached_ofAShortcutKind_logsPlacedButDoesNotObserve() = runTest {
        updates(FakeWidgetSurface(WidgetKind.Add to 1)).onFirstAttached(WidgetKind.Add)
        runCurrent()

        verify(exactly = 1) { analytics.logEvent("widget_placed", mapOf("widget_kind" to "add")) }
        assertThat(rows.subscriptionCount.value).isEqualTo(0)
    }

    @Test
    fun attachingAnInboxWidgetNextToToday_logsPlacedOnceForInboxOnly() = runTest {
        val updates = updates(FakeWidgetSurface(WidgetKind.Today to 1, WidgetKind.Inbox to 1))

        updates.start()
        runCurrent()
        updates.onFirstAttached(WidgetKind.Inbox)
        runCurrent()

        // 합으로 판정하면 이미 오늘 위젯이 있어 0 → 1 이 아니므로 놓음이 나가지 않는다.
        verify(exactly = 1) { analytics.logEvent("widget_placed", any()) }
        verify(exactly = 1) { analytics.logEvent("widget_placed", mapOf("widget_kind" to "inbox")) }
    }

    @Test
    fun onDetached_logsRemovedWithTheKind_withoutACount() = runTest {
        updates(FakeWidgetSurface(WidgetKind.Today to 1)).onDetached(WidgetKind.Today)

        verify(exactly = 1) { analytics.logEvent("widget_removed", mapOf("widget_kind" to "today")) }
    }

    @Test
    fun observing_isNotDuplicated_whenStartedTwice() = runTest {
        val surface = FakeWidgetSurface(WidgetKind.Today to 1)
        val updates = updates(surface)

        updates.start()
        updates.onFirstAttached(WidgetKind.Today)
        runCurrent()
        rows.emit(emptyList())
        runCurrent()

        // 중복 수집은 방출 하나에 갱신을 두 번 부른다.
        assertThat(rows.subscriptionCount.value).isEqualTo(1)
        assertThat(surface.updates).isEqualTo(1)
    }

    @Test
    fun onLastDetached_releasesTheSubscription_whenNoTaskWidgetIsLeft() = runTest {
        val surface = FakeWidgetSurface(WidgetKind.Today to 1, WidgetKind.Add to 1)
        val updates = updates(surface)

        updates.start()
        runCurrent()
        surface.counts.remove(WidgetKind.Today)
        updates.onLastDetached()
        runCurrent()
        rows.emit(emptyList())
        runCurrent()

        assertThat(rows.subscriptionCount.value).isEqualTo(0)
        assertThat(surface.updates).isEqualTo(0)
    }

    @Test
    fun onLastDetached_ofOneKind_keepsObserving_whileAnotherTaskKindIsAttached() = runTest {
        val surface = FakeWidgetSurface(WidgetKind.Today to 1, WidgetKind.CalendarDay to 1)
        val updates = updates(surface)

        updates.start()
        runCurrent()
        surface.counts.remove(WidgetKind.Today)
        updates.onLastDetached()
        runCurrent()
        rows.emit(emptyList())
        runCurrent()

        assertThat(rows.subscriptionCount.value).isEqualTo(1)
        assertThat(surface.updates).isEqualTo(1)
    }

    @Test
    fun widgetCount_isClearedOnce_acrossLaunches() = runTest {
        val preferences = preferences()
        val surface = FakeWidgetSurface(WidgetKind.Today to 1)

        updates(surface, preferences).start()
        runCurrent()
        val nextLaunch = updates(surface, preferences)
        nextLaunch.start()
        nextLaunch.onFirstAttached(WidgetKind.Inbox)
        nextLaunch.onDetached(WidgetKind.Inbox)
        nextLaunch.onLastDetached()
        runCurrent()

        verify(exactly = 1) { analytics.setUserProperty("widget_count", null) }
        verify(exactly = 1) { analytics.setUserProperty(any(), any()) }
    }

    /** 기기에 남는 마커 — 같은 대역을 넘기면 다음 실행이 같은 값을 읽는다. */
    private fun preferences(): WidgetPreferencesDataSource {
        var cleared = false
        return mockk {
            coEvery { isWidgetCountCleared() } answers { cleared }
            coEvery { markWidgetCountCleared() } answers { cleared = true }
        }
    }

    private fun TestScope.updates(
        surface: WidgetSurface,
        preferences: WidgetPreferencesDataSource = preferences(),
    ) = TodayTasksWidgetUpdates(
        tasks = WidgetTasksRepository(taskDao, Clock.systemDefaultZone(), mockk(relaxed = true)),
        surface = surface,
        analytics = analytics,
        preferences = preferences,
        // 관찰은 끝나지 않는다 — `runTest` 가 기다리지 않는 스코프여야 한다.
        scope = backgroundScope,
    )

    private class FakeWidgetSurface(vararg attached: Pair<WidgetKind, Int>) : WidgetSurface {
        val counts = mutableMapOf(*attached)
        var updates = 0
            private set

        override suspend fun attachedCounts(): Map<WidgetKind, Int> = counts.toMap()

        override suspend fun updateAll() {
            updates++
        }
    }
}
