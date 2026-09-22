package com.untangle.feature.widget.presentation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CheckTaskActionTest {

    @Test
    fun checkFeedback_staysVisibleForTwoHundredMilliseconds() {
        assertThat(CHECK_FEEDBACK_MILLIS).isEqualTo(200L)
    }
}
