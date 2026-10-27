package com.untangle.feature.widget

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.deeplink.WidgetKind
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

class WidgetAnalyticsTest {

    private val analytics = mockk<AnalyticsHelper>(relaxed = true)

    @Test
    fun logWidgetTaskStatusChanged_carriesTheSampleFlagAndKind() {
        analytics.logWidgetTaskStatusChanged("t1", sizeAtCreation = 45, isSample = true, kind = WidgetKind.Today)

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
                    "widget_kind" to "today",
                ),
            )
        }
    }
}
