package com.untangle.feature.chat.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.component.DumpCardView
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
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
class ChatConfirmationLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun dumpRows_keepIndependentTouchTargets_whenDateLinesAreAbsent() {
        val firstTitle = "장보기 목록 적기"
        val secondTitle = "분리수거 하기"
        compose.setContent {
            UntangleTheme {
                Box(Modifier.width(320.dp)) {
                    DumpCardView(
                        card = MessageUiState.DumpCard(
                            id = "dump#1",
                            items = listOf(
                                TaskUiState(id = "first", title = firstTitle),
                                TaskUiState(id = "second", title = secondTitle),
                            ),
                            checked = setOf("first", "second"),
                        ),
                        onToggle = {},
                        onSave = {},
                    )
                }
            }
        }

        val first = compose.onNodeWithText(firstTitle).getUnclippedBoundsInRoot()
        val second = compose.onNodeWithText(secondTitle).getUnclippedBoundsInRoot()
        val centerDistance = (second.top.value + second.bottom.value - first.top.value - first.bottom.value) / 2f

        assertWithMessage("date-less dump row centers must be at least 48dp apart")
            .that(centerDistance)
            .isAtLeast(48f)
    }
}
