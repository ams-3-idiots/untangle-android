package com.untangle.feature.widget

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.widget.presentation.WidgetSurface
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifySequence
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WidgetPresenceTest {

    private val analytics = mockk<AnalyticsHelper>(relaxed = true)

    @Test
    fun sync_writesTheProperty_withoutLoggingAChange() = runTest {
        presence(attached = 2).sync()

        // 앱 시작·주기 갱신은 값을 맞추기만 한다 — 그때마다 배치 이벤트가 나가면 안 된다.
        verify(exactly = 1) { analytics.setUserProperty(WIDGET_COUNT, "2+") }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun reportFirstAttached_logsPlacedWithTheCountAtThatMoment() = runTest {
        var finished = false

        presence(attached = 1).reportFirstAttachedAsync { finished = true }
        assertThat(finished).isFalse()
        runCurrent()

        verifySequence {
            analytics.setUserProperty(WIDGET_COUNT, "1")
            analytics.logEvent("widget_placed", mapOf(WIDGET_COUNT to 1))
        }
        assertThat(finished).isTrue()
    }

    @Test
    fun reportDetached_logsRemovedAndRewritesTheProperty() = runTest {
        var finished = false

        presence(attached = 0).reportDetachedAsync { finished = true }
        assertThat(finished).isFalse()
        runCurrent()

        verifySequence {
            analytics.setUserProperty(WIDGET_COUNT, "0")
            analytics.logEvent("widget_removed", mapOf(WIDGET_COUNT to 0))
        }
        assertThat(finished).isTrue()
    }

    @Test
    fun theCount_isReadFresh_notAccumulatedFromCallbacks() = runTest {
        // 콜백으로 누적하면 복원·재설치 뒤 어긋난 값이 영구히 남는다.
        val surface = CountingSurface(attached = 3)
        val presence = WidgetPresence(surface, analytics, backgroundScope)

        presence.reportFirstAttachedAsync {}
        presence.reportDetachedAsync {}
        runCurrent()

        assertThat(surface.reads).isEqualTo(2)
        verify(exactly = 2) { analytics.setUserProperty(WIDGET_COUNT, "2+") }
    }

    @Test
    fun overlappingReports_finishInBroadcastOrder() = runTest {
        val surface = BlockingSurface()
        val presence = WidgetPresence(surface, analytics, backgroundScope)
        val finished = mutableListOf<String>()

        presence.reportFirstAttachedAsync { finished += "placed" }
        runCurrent()
        presence.reportDetachedAsync { finished += "removed" }
        runCurrent()

        verify(exactly = 0) { analytics.logEvent(any(), any()) }
        surface.releaseFirstRead.complete(Unit)
        runCurrent()

        verifySequence {
            analytics.setUserProperty(WIDGET_COUNT, "1")
            analytics.logEvent("widget_placed", mapOf(WIDGET_COUNT to 1))
            analytics.setUserProperty(WIDGET_COUNT, "0")
            analytics.logEvent("widget_removed", mapOf(WIDGET_COUNT to 0))
        }
        assertThat(finished).containsExactly("placed", "removed").inOrder()
    }

    private fun TestScope.presence(attached: Int) =
        WidgetPresence(CountingSurface(attached), analytics, backgroundScope)

    private class CountingSurface(private val attached: Int) : WidgetSurface {
        var reads = 0
            private set

        override suspend fun attachedCount(): Int {
            reads++
            return attached
        }

        override suspend fun updateAll() = Unit
    }

    private class BlockingSurface : WidgetSurface {
        val releaseFirstRead = CompletableDeferred<Unit>()
        private var reads = 0

        override suspend fun attachedCount(): Int {
            reads++
            return if (reads == 1) {
                releaseFirstRead.await()
                1
            } else {
                0
            }
        }

        override suspend fun updateAll() = Unit
    }
}
