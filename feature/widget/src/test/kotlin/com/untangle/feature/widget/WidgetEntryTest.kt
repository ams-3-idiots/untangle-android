package com.untangle.feature.widget

import androidx.core.net.toUri
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// `@Config(sdk = [34])`: Robolectric 4.14.1 supports SDK <= 35 while `compileSdk` is 36 —
// booting the default fails.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetEntryTest {

    @Test
    fun eachUri_roundTripsToItsOwnEntry() {
        assertThat(widgetEntryFrom(widgetHomeUri())).isEqualTo(WidgetEntry.Home)
        assertThat(widgetEntryFrom(widgetAddUri())).isEqualTo(WidgetEntry.AddTodo)
        assertThat(widgetEntryFrom(widgetTaskUri("abc", "2026-09-22")))
            .isEqualTo(WidgetEntry.OpenTodo(taskId = "abc", logicalDay = "2026-09-22"))
    }

    @Test
    fun theThreeUris_areAllDifferent() {
        val uris = listOf(widgetHomeUri(), widgetAddUri(), widgetTaskUri("abc", "2026-09-22"))
            .map { it.toString() }

        assertThat(uris.toSet()).hasSize(3)
    }

    @Test
    fun taskUris_differPerTask() {
        assertThat(widgetTaskUri("a", "2026-09-22").toString())
            .isNotEqualTo(widgetTaskUri("b", "2026-09-22").toString())
    }

    @Test
    fun taskUri_keepsTheIdThroughTheRoundTrip() {
        val id = "5f2b1c8e-0000-4a11-9c33-abcdef012345"

        assertThat(widgetEntryFrom(widgetTaskUri(id, "2026-09-22")))
            .isEqualTo(WidgetEntry.OpenTodo(id, logicalDay = "2026-09-22"))
    }

    @Test
    fun taskUri_changesAtTheLogicalDayBoundary() {
        assertThat(widgetTaskUri("a", "2026-09-21").toString())
            .isNotEqualTo(widgetTaskUri("a", "2026-09-22").toString())
    }

    @Test
    fun aPreviousDayTaskEntry_isMarkedStale() {
        val entry = widgetEntryFrom(widgetTaskUri("a", "1900-01-01")) as WidgetEntry.OpenTodo

        assertThat(entry.isCurrentLogicalDay).isFalse()
    }

    @Test
    fun aLegacyTaskUri_withoutADay_remainsOpenable() {
        val entry = widgetEntryFrom("$WIDGET_SCHEME://task/a".toUri()) as WidgetEntry.OpenTodo

        assertThat(entry.logicalDay).isNull()
        assertThat(entry.isCurrentLogicalDay).isTrue()
    }

    @Test
    fun otherSchemes_areNotWidgetEntries() {
        assertThat(widgetEntryFrom("untangle-reminder://task/abc".toUri())).isNull()
        assertThat(widgetEntryFrom("https://untangle.ai.kr/task/abc".toUri())).isNull()
        assertThat(widgetEntryFrom(null)).isNull()
    }

    @Test
    fun unknownWidgetPaths_areNotEntries() {
        assertThat(widgetEntryFrom("$WIDGET_SCHEME://nope".toUri())).isNull()
        assertThat(widgetEntryFrom("$WIDGET_SCHEME://task".toUri())).isNull()
    }
}
