package com.untangle.feature.widget

import androidx.core.net.toUri
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric 4.14.1은 SDK <= 35만 지원하는데 compileSdk는 37이라 sdk를 고정한다.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetEntryTest {

    private val analytics = mockk<AnalyticsHelper>(relaxed = true)

    @Test
    fun taskUri_roundTripsIdDayRemainingAndSample() {
        val entry = widgetEntryFrom(widgetTaskUri("t1", "2026-06-02", isSample = true, remainingCount = 3))

        assertThat(entry).isEqualTo(
            WidgetEntry.OpenTodo(taskId = "t1", logicalDay = "2026-06-02", isSample = true, remainingCount = 3),
        )
    }

    @Test
    fun taskUri_roundTripsAnOrdinaryRowAsNotSample() {
        val entry = widgetEntryFrom(widgetTaskUri("t1", "2026-06-02", isSample = false, remainingCount = 1))

        assertThat((entry as WidgetEntry.OpenTodo).isSample).isFalse()
    }

    @Test
    fun taskUri_withoutTheSampleParameter_readsAsNotSample() {
        val entry = widgetEntryFrom("$WIDGET_SCHEME://task/t1?day=2026-06-02&remaining=2".toUri())

        assertThat((entry as WidgetEntry.OpenTodo).isSample).isFalse()
    }

    @Test
    fun logWidgetEntry_carriesTheSampleFlagOnlyWhenARowWasOpened() {
        analytics.logWidgetEntry(WidgetEntry.OpenTodo("t1", "2026-06-02", isSample = true, remainingCount = 3))
        analytics.logWidgetEntry(WidgetEntry.Home(remainingCount = 3))
        analytics.logWidgetEntry(WidgetEntry.AddTodo(remainingCount = 3))

        verify(exactly = 1) {
            analytics.logEvent(
                "widget_opened",
                mapOf("target" to "task", "task_id" to "t1", "is_sample" to true, "remaining_count" to 3),
            )
        }
        verify(exactly = 1) {
            analytics.logEvent("widget_opened", mapOf("target" to "home", "remaining_count" to 3))
        }
        verify(exactly = 1) { analytics.logEvent("widget_add_opened", mapOf("remaining_count" to 3)) }
    }

    @Test
    fun logWidgetTaskStatusChanged_carriesTheSampleFlag() {
        analytics.logWidgetTaskStatusChanged("t1", sizeAtCreation = 45, isSample = true)

        verify(exactly = 1) {
            analytics.logEvent(
                "task_status_changed",
                mapOf(
                    "task_id" to "t1",
                    "is_sample" to true,
                    "parent_id" to null,
                    "from" to "active",
                    "to" to "done",
                    "size_at_creation" to 45,
                    "is_split" to null,
                    "subtask_count" to null,
                    "completed_subtasks" to null,
                    "source" to "widget",
                ),
            )
        }
    }
}
