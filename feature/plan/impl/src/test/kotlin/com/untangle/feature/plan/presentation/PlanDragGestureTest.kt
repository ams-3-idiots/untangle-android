package com.untangle.feature.plan.presentation

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.presentation.component.BlockDragState
import com.untangle.feature.plan.presentation.component.blockDragGesture
import com.untangle.feature.plan.presentation.contract.PlanContract
import java.time.LocalTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PlanDragGestureTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun timelineMove_doesNotCompensateNextAnytimeHeightChange() {
        val drag = dropOnTimeline(fromAnytime = false)
        compose.runOnIdle { assertThat(drag.dropResizePending).isFalse() }
    }

    @Test
    fun anytimeToTimeline_compensatesAnytimeHeightChange() {
        val drag = dropOnTimeline(fromAnytime = true)
        compose.runOnIdle { assertThat(drag.dropResizePending).isTrue() }
    }

    private fun dropOnTimeline(fromAnytime: Boolean): BlockDragState {
        val drag = BlockDragState().apply {
            timelineScroll = ScrollState(0)
            viewport = Rect(0f, 0f, 10_000f, 10_000f)
        }
        val drops = mutableListOf<LocalTime?>()
        val block = PlanContract.TimelineBlock(
            taskId = "task", title = "과제", isDone = false,
            subtaskCount = 0, completedSubtaskCount = 0,
            topDp = 0f, heightDp = 96f, column = 0, columnCount = 1,
            showsSubtaskMeta = false, startMinute = 600, blockMinutes = 60,
            isSelectable = true, isDraggable = true,
        )
        compose.setContent {
            UntangleTheme {
                Box(Modifier.size(200.dp).testTag("block").blockDragGesture(
                    block = block, drag = drag, fromAnytime = fromAnytime, onDrop = { drops.add(it) },
                ))
            }
        }
        compose.onNodeWithTag("block").performTouchInput {
            down(center)
            advanceEventTime(700)
            moveBy(Offset(0f, 100f))
            up()
        }
        compose.runOnIdle {
            assertThat(drops).hasSize(1)
            assertThat(drops.single()).isNotNull()
            assertThat(drag.placedStartMinute).isNotNull()
        }
        return drag
    }
}
