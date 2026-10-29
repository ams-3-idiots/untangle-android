package com.untangle.feature.widget

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.widget.domain.model.WidgetKind
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

class WidgetAnalyticsTest {

    private val analytics = mockk<AnalyticsHelper>(relaxed = true)

    @Test
    fun widgetKindWire_isTheValueBothPlatformsSend() {
        assertThat(WidgetKind.entries.associate { it to it.wire }).containsExactly(
            WidgetKind.TodayPlan, "today_plan",
            WidgetKind.Inbox, "inbox",
            WidgetKind.Add, "add",
            WidgetKind.Voice, "voice",
        ).inOrder()
    }

    @Test
    fun logWidgetTaskStatusChanged_carriesTheSampleFlagAndKind() {
        analytics.logWidgetTaskStatusChanged("t1", sizeAtCreation = 45, isSample = true, kind = WidgetKind.TodayPlan)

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
                    "widget_kind" to "today_plan",
                ),
            )
        }
    }
}
