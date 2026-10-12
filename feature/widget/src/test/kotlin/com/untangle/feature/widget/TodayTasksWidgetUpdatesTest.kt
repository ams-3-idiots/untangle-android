package com.untangle.feature.widget

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.widget.data.repository.WidgetTasksRepository
import com.untangle.feature.widget.presentation.WidgetSurface
import io.mockk.every
import io.mockk.mockk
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

    @Test
    fun start_doesNotObserve_whenNoWidgetIsAttached() = runTest {
        val surface = FakeWidgetSurface(attached = 0)

        updates(surface).start()
        runCurrent()

        // 아무도 보지 않는 갱신에 DB 구독을 쓰지 않는다.
        assertThat(rows.subscriptionCount.value).isEqualTo(0)
        assertThat(surface.updates).isEqualTo(0)
    }

    @Test
    fun start_updatesOnEveryEmission_whenAWidgetIsAttached() = runTest {
        val surface = FakeWidgetSurface(attached = 1)

        updates(surface).start()
        runCurrent()
        rows.emit(emptyList())
        rows.emit(emptyList())
        runCurrent()

        assertThat(surface.updates).isEqualTo(2)
    }

    @Test
    fun onFirstAttached_observes_evenAfterStartFoundNoWidget() = runTest {
        val surface = FakeWidgetSurface(attached = 0)
        val updates = updates(surface)

        updates.start()
        runCurrent()
        updates.onFirstAttached()
        runCurrent()
        rows.emit(emptyList())
        runCurrent()

        assertThat(surface.updates).isEqualTo(1)
    }

    @Test
    fun observing_isNotDuplicated_whenStartedTwice() = runTest {
        val surface = FakeWidgetSurface(attached = 1)
        val updates = updates(surface)

        updates.start()
        updates.onFirstAttached()
        runCurrent()
        rows.emit(emptyList())
        runCurrent()

        // 중복 수집은 방출 하나에 갱신을 두 번 부른다.
        assertThat(rows.subscriptionCount.value).isEqualTo(1)
        assertThat(surface.updates).isEqualTo(1)
    }

    @Test
    fun onLastDetached_releasesTheSubscription() = runTest {
        val surface = FakeWidgetSurface(attached = 1)
        val updates = updates(surface)

        updates.start()
        runCurrent()
        updates.onLastDetached()
        runCurrent()
        rows.emit(emptyList())
        runCurrent()

        assertThat(rows.subscriptionCount.value).isEqualTo(0)
        assertThat(surface.updates).isEqualTo(0)
    }

    private fun TestScope.updates(surface: WidgetSurface) = TodayTasksWidgetUpdates(
        tasks = WidgetTasksRepository(taskDao, Clock.systemDefaultZone(), mockk(relaxed = true)),
        surface = surface,
        presence = WidgetPresence(surface, mockk<AnalyticsHelper>(relaxed = true), backgroundScope),
        // 관찰은 끝나지 않는다 — `runTest` 가 기다리지 않는 스코프여야 한다.
        scope = backgroundScope,
    )

    private class FakeWidgetSurface(private val attached: Int) : WidgetSurface {
        var updates = 0
            private set

        override suspend fun attachedCount(): Int = attached

        override suspend fun updateAll() {
            updates++
        }
    }
}
