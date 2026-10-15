package com.untangle.feature.plan.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.presentation.component.TimelineBlockCard
import com.untangle.feature.plan.presentation.contract.PlanContract
import com.untangle.feature.plan.presentation.util.blockHeightDp
import com.untangle.feature.plan.presentation.util.showsSubtaskMeta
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
class TimelineCardLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun fifteenMinuteTitle_fitsCard_atDefaultAndDeviceFontScale() {
        val fontScale = mutableStateOf(1f)
        val block = PlanContract.TimelineBlock(
            taskId = "task", title = "과제 제출하기", isDone = false,
            subtaskCount = 2, completedSubtaskCount = 0,
            topDp = 1f, heightDp = blockHeightDp(15), column = 0, columnCount = 1,
            showsSubtaskMeta = showsSubtaskMeta(blockHeightDp(15)),
            startMinute = 600, blockMinutes = 15, isSelectable = true, isDraggable = true,
        )
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale.value)) {
                UntangleTheme {
                    Box(Modifier.width(280.dp).height(block.heightDp.dp)) {
                        TimelineBlockCard(block, onToggleDone = {}, onClick = {}, modifier = Modifier.testTag("card"))
                    }
                }
            }
        }
        listOf(1f, 1.15f).forEach { scale ->
            compose.runOnIdle { fontScale.value = scale }
            val card = compose.onNodeWithTag("card").getUnclippedBoundsInRoot()
            val title = compose.onNodeWithText(block.title, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertThat((card.bottom - card.top).value).isWithin(0.1f).of(22f)
            assertWithMessage("scale=%s card=%s title=%s", scale, card, title).that(title.top.value).isAtLeast(card.top.value)
            assertWithMessage("scale=%s card=%s title=%s", scale, card, title).that(title.bottom.value).isAtMost(card.bottom.value)
            assertThat(block.showsSubtaskMeta).isFalse()
        }
    }
}
