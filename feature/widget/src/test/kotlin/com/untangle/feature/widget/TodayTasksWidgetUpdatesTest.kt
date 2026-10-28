package com.untangle.feature.widget

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.widget.data.repository.WidgetTasksRepository
import com.untangle.feature.widget.presentation.WidgetSurface
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import com.untangle.feature.widget.presentation.calendarday.CalendarDayRefreshAlarm
import com.untangle.feature.widget.presentation.util.CalendarDayTimeline

@OptIn(ExperimentalCoroutinesApi::class)
class TodayTasksWidgetUpdatesTest {

    // 버퍼가 없으면 `emit` 이 수집을 기다리며 멈춰 테스트가 수집 순서에 얽힌다. 끝 시각을 재는 한 번 읽기가
    // 마지막 값을 받도록 하나를 다시 준다.
    private val rows = MutableSharedFlow<List<TaskEntity>>(replay = 1, extraBufferCapacity = 8)
    private val taskDao = mockk<TaskDao> {
        every { observeActiveParents(any()) } returns rows
    }
    private val analytics = mockk<AnalyticsHelper>(relaxed = true)
    private val calendarDayRefresh = mockk<CalendarDayRefreshAlarm>(relaxed = true)

    @Test
    fun taskChange_reschedulesTheCalendarDayRefresh_atTheEarliestBlockEnd() = runTest {
        calendarDayWidgetPlaced(rows = emptyList())

        updates(FakeWidgetSurface(WidgetKind.CalendarDay to 1)).start()
        runCurrent()
        rows.emit(listOf(entity(id = "t1200", plannedTime = "12:00", estimatedMinutes = 60)))
        runCurrent()

        verify(exactly = 1) { calendarDayRefresh.schedule(Instant.parse("2026-06-02T13:00:00Z").toEpochMilli()) }
    }

    @Test
    fun taskChange_cancelsTheCalendarDayRefresh_whenNoCalendarDayWidgetIsPlaced() = runTest {
        every { calendarDayRefresh.isWidgetPlaced() } returns false

        updates(FakeWidgetSurface(WidgetKind.CalendarDay to 1)).start()
        runCurrent()
        rows.emit(emptyList())
        runCurrent()

        verify(exactly = 0) { calendarDayRefresh.schedule(any()) }
        verify(exactly = 1) { calendarDayRefresh.cancel() }
        // 관찰의 구독 하나뿐이다 — 끝 시각을 재는 읽기를 하지 않는다.
        verify(exactly = 1) { taskDao.observeActiveParents(any()) }
    }

    @Test
    fun calendarDayRefresh_redrawsWithoutAWrite_andSchedulesTheNextEnd() = runTest {
        calendarDayWidgetPlaced(rows = emptyList())
        val surface = FakeWidgetSurface(WidgetKind.CalendarDay to 1)

        updates(surface).onCalendarDayRefresh()
        runCurrent()

        assertThat(surface.updates).isEqualTo(1)
        // 끝 시각이 있는 행이 남지 않으면 다음 자정에 건다 — 그때 다음 날의 할 일로 다시 그린다.
        verify(exactly = 1) { calendarDayRefresh.schedule(Instant.parse("2026-06-03T00:00:00Z").toEpochMilli()) }
    }

    @Test
    fun calendarDayWidgetsChanged_cancels_afterTheLastCalendarDayWidgetIsRemoved() = runTest {
        every { calendarDayRefresh.isWidgetPlaced() } returns false

        updates(FakeWidgetSurface()).onCalendarDayWidgetsChanged()
        runCurrent()

        verify(exactly = 1) { calendarDayRefresh.cancel() }
    }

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
        val surface = FakeWidgetSurface(WidgetKind.CalendarDay to 1)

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
        updates(FakeWidgetSurface(WidgetKind.CalendarDay to 1)).start()
        runCurrent()

        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun onFirstAttached_observes_evenAfterStartFoundNoWidget() = runTest {
        val surface = FakeWidgetSurface()
        val updates = updates(surface)

        updates.start()
        runCurrent()
        updates.onFirstAttached(WidgetKind.CalendarDay)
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
    fun attachingAnInboxWidgetNextToCalendarDay_logsPlacedOnceForInboxOnly() = runTest {
        val updates = updates(FakeWidgetSurface(WidgetKind.CalendarDay to 1, WidgetKind.Inbox to 1))

        updates.start()
        runCurrent()
        updates.onFirstAttached(WidgetKind.Inbox)
        runCurrent()

        // 합으로 판정하면 이미 캘린더 하루 위젯이 있어 0 → 1 이 아니므로 생성 이벤트가 나가지 않는다.
        verify(exactly = 1) { analytics.logEvent("widget_placed", any()) }
        verify(exactly = 1) { analytics.logEvent("widget_placed", mapOf("widget_kind" to "inbox")) }
    }

    @Test
    fun onDetached_logsRemovedWithTheKind_withoutACount() = runTest {
        updates(FakeWidgetSurface(WidgetKind.Inbox to 1)).onDetached(WidgetKind.Inbox)

        verify(exactly = 1) { analytics.logEvent("widget_removed", mapOf("widget_kind" to "inbox")) }
    }

    @Test
    fun onLastDetached_logsLastRemovedOnceWithTheKind() = runTest {
        updates(FakeWidgetSurface()).onLastDetached(WidgetKind.Inbox)
        runCurrent()

        verify(exactly = 1) { analytics.logEvent("widget_last_removed", any()) }
        verify(exactly = 1) { analytics.logEvent("widget_last_removed", mapOf("widget_kind" to "inbox")) }
    }

    @Test
    fun observing_isNotDuplicated_whenStartedTwice() = runTest {
        val surface = FakeWidgetSurface(WidgetKind.CalendarDay to 1)
        val updates = updates(surface)

        updates.start()
        updates.onFirstAttached(WidgetKind.CalendarDay)
        runCurrent()
        rows.emit(emptyList())
        runCurrent()

        // 중복 수집은 방출 하나에 갱신을 두 번 부른다.
        assertThat(rows.subscriptionCount.value).isEqualTo(1)
        assertThat(surface.updates).isEqualTo(1)
    }

    @Test
    fun onLastDetached_releasesTheSubscription_whenNoTaskWidgetIsLeft() = runTest {
        val surface = FakeWidgetSurface(WidgetKind.CalendarDay to 1, WidgetKind.Add to 1)
        val updates = updates(surface)

        updates.start()
        runCurrent()
        surface.counts.remove(WidgetKind.CalendarDay)
        updates.onLastDetached(WidgetKind.CalendarDay)
        runCurrent()
        rows.emit(emptyList())
        runCurrent()

        assertThat(rows.subscriptionCount.value).isEqualTo(0)
        assertThat(surface.updates).isEqualTo(0)
    }

    @Test
    fun onLastDetached_ofOneKind_keepsObserving_whileAnotherTaskKindIsAttached() = runTest {
        val surface = FakeWidgetSurface(WidgetKind.Inbox to 1, WidgetKind.CalendarDay to 1)
        val updates = updates(surface)

        updates.start()
        runCurrent()
        surface.counts.remove(WidgetKind.Inbox)
        updates.onLastDetached(WidgetKind.Inbox)
        runCurrent()
        rows.emit(emptyList())
        runCurrent()

        assertThat(rows.subscriptionCount.value).isEqualTo(1)
        assertThat(surface.updates).isEqualTo(1)
    }

    @Test
    fun onFirstAttached_duringTheCountOfAPreviousDetach_keepsObserving() = runTest {
        // 막 붙은 위젯은 Glance 수신기 목록에 아직 없어 세면 0이다.
        val surface = FakeWidgetSurface()
        val updates = updates(surface)

        updates.onFirstAttached(WidgetKind.CalendarDay)
        runCurrent()
        updates.onLastDetached(WidgetKind.CalendarDay)
        updates.onFirstAttached(WidgetKind.CalendarDay)
        runCurrent()

        assertThat(rows.subscriptionCount.value).isEqualTo(1)
    }

    @Test
    fun start_clearsWidgetCount_andAttachingOrDetachingNeverSetsIt() = runTest {
        val updates = updates(FakeWidgetSurface(WidgetKind.CalendarDay to 1))

        updates.start()
        updates.onFirstAttached(WidgetKind.Inbox)
        updates.onDetached(WidgetKind.Inbox)
        updates.onLastDetached(WidgetKind.CalendarDay)
        runCurrent()

        verify(exactly = 1) { analytics.setUserProperty("widget_count", null) }
        verify(exactly = 1) { analytics.setUserProperty(any(), any()) }
    }

    private fun TestScope.updates(surface: WidgetSurface): TodayTasksWidgetUpdates {
        val tasks = WidgetTasksRepository(taskDao, mockk(relaxed = true))
        return TodayTasksWidgetUpdates(
            tasks = tasks,
            timeline = CalendarDayTimeline(tasks, CLOCK),
            surface = surface,
            analytics = analytics,
            calendarDayRefresh = calendarDayRefresh,
            // 관찰은 끝나지 않는다 — `runTest` 가 기다리지 않는 스코프여야 한다.
            scope = backgroundScope,
        )
    }

    private fun calendarDayWidgetPlaced(rows: List<TaskEntity>) {
        every { calendarDayRefresh.isWidgetPlaced() } returns true
        this.rows.tryEmit(rows)
    }

    private fun entity(id: String, plannedTime: String?, estimatedMinutes: Int?) = TaskEntity(
        id = id,
        title = "task-$id",
        plannedFor = "2026-06-02",
        sortOrder = 1024,
        createdAt = "2026-06-02T00:00:00.000Z",
        updatedAt = "2026-06-02T00:00:00.000Z",
        plannedTime = plannedTime,
        estimatedMinutes = estimatedMinutes,
    )

    private companion object {
        val CLOCK: Clock = Clock.fixed(Instant.parse("2026-06-02T12:30:00Z"), ZoneId.of("UTC"))
    }

    private class FakeWidgetSurface(vararg attached: Pair<WidgetKind, Int>) : WidgetSurface {
        val counts = mutableMapOf(*attached)
        var updates = 0
            private set

        override suspend fun attachedCounts(): Map<WidgetKind, Int> = counts.toMap()

        override suspend fun updateAll() {
            updates++
        }

        override suspend fun publishPreviews() = Unit
    }
}
