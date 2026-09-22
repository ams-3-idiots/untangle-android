package com.untangle.feature.widget.presentation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WidgetCheckFeedbackTest {

    @Test
    fun checkFeedback_staysVisibleForTwoHundredMilliseconds() {
        assertThat(CHECK_FEEDBACK_MILLIS).isEqualTo(200L)
    }

    @Test
    fun checkFeedback_tracksConcurrentRowsAndRejectsDuplicateTap() {
        val state = WidgetCheckFeedbackState()

        assertThat(state.begin("first")).isTrue()
        assertThat(state.begin("second")).isTrue()
        assertThat(state.begin("first")).isFalse()
        assertThat(state.taskIds).containsExactly("first", "second")

        state.finish("first")

        assertThat(state.taskIds).containsExactly("second")
    }
}
