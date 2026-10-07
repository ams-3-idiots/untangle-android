package com.untangle.feature.timer.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.timer.R
import com.untangle.feature.timer.domain.model.Task
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerSession
import com.untangle.feature.timer.notification.formatClock
import com.untangle.feature.timer.presentation.component.TimerRing
import com.untangle.feature.timer.presentation.component.TimerFinishedContent
import com.untangle.feature.timer.presentation.component.TimerRingCenter
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h900dp")
@LooperMode(LooperMode.Mode.PAUSED)
class TimerLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun finishedActions_keepFullHeight_andRemainReachable_onShortScreen() {
        compose.setContent {
            UntangleTheme {
                TimerFinishedContent(
                    plannedMinutes = 25,
                    title = "보고서",
                    onComplete = {}, onExtend = {}, onBreak = {}, onFinish = {},
                    modifier = Modifier.requiredSize(width = 360.dp, height = 572.dp),
                )
            }
        }
        val context = RuntimeEnvironment.getApplication()
        listOf(
            R.string.timer_complete_button to 54f,
            R.string.timer_extend_button to 52f,
            R.string.timer_break_button to 52f,
            R.string.timer_finish_button to 48f,
        ).forEach { (label, height) ->
            val action = compose.onNodeWithText(context.getString(label))
            action.performScrollTo().assertIsDisplayed()
            val bounds = action.fetchSemanticsNode().boundsInRoot
            assertThat(bounds.height / context.resources.displayMetrics.density).isWithin(1f).of(height)
        }
    }

    @Test
    fun ringTime_staysCentered_whenEndTimeOrPausedLabelChanges() {
        val labels = mutableStateOf<Pair<String?, String?>>(null to null)
        compose.setContent {
            UntangleTheme {
                TimerRing(
                    progress = 0f,
                    color = UntangleTheme.colors.primary.strong,
                    modifier = Modifier.testTag("ring"),
                ) {
                    TimerRingCenter(
                        remainingText = "18:42",
                        endsAtLabel = labels.value.first,
                        pausedLabel = labels.value.second,
                    )
                }
            }
        }
        val initial = compose.onNodeWithText("18:42").fetchSemanticsNode().boundsInRoot
        val ring = compose.onNodeWithTag("ring").fetchSemanticsNode().boundsInRoot
        assertThat(initial.center.y).isWithin(1f).of(ring.center.y)

        listOf("오후 3:03" to null, null to "일시 정지됨", null to null).forEach { next ->
            compose.runOnIdle { labels.value = next }
            val bounds = compose.onNodeWithText("18:42").fetchSemanticsNode().boundsInRoot
            assertThat(bounds.top).isWithin(1f).of(initial.top)
            assertThat(bounds.bottom).isWithin(1f).of(initial.bottom)
        }
    }

    @Test
    fun sessionLayout_keepsRingAndSubtaskHeader_whenPhaseChanges() {
        val state = mutableStateOf(
            TimerContract.State(task = Task(id = "task", title = "발표 자료 만들기", subtasks = emptyList())),
        )
        compose.setContent {
            UntangleTheme {
                Box(Modifier.requiredSize(width = 402.dp, height = 900.dp)) {
                    TimerScreen(state = state.value, onIntent = {})
                }
            }
        }
        val context = RuntimeEnvironment.getApplication()
        val readyTime = compose.onNodeWithText(formatClock(context, state.value.displaySeconds))
            .fetchSemanticsNode().boundsInRoot
        val headerText = context.getString(R.string.timer_subtask_header)
        val readyHeader = compose.onNodeWithText(headerText).fetchSemanticsNode().boundsInRoot
        val running = TimerSession(
            mode = TimerMode.POMODORO,
            anchorElapsed = 25 * MILLIS_PER_MINUTE,
            plannedMillis = 25 * MILLIS_PER_MINUTE,
            segment = null,
        )
        val phases = listOf(
            running,
            running.copy(pausedAtElapsed = 0L),
            running.copy(
                mode = TimerMode.BREAK,
                anchorElapsed = 5 * MILLIS_PER_MINUTE,
                plannedMillis = 5 * MILLIS_PER_MINUTE,
            ),
            null,
        )

        phases.forEach { session ->
            compose.runOnIdle { state.value = state.value.copy(session = session) }
            val time = compose.onNodeWithText(formatClock(context, state.value.displaySeconds))
                .fetchSemanticsNode().boundsInRoot
            assertWithMessage("phase=%s", state.value.phase).that(time.center.y).isWithin(1f).of(readyTime.center.y)
            if (state.value.isSubtasksVisible) {
                val header = compose.onNodeWithText(headerText).fetchSemanticsNode().boundsInRoot
                assertThat(header.top).isWithin(1f).of(readyHeader.top)
            }
        }
    }
}
