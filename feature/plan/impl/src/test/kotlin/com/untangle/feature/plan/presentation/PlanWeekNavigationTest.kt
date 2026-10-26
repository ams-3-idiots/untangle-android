package com.untangle.feature.plan.presentation

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.google.common.truth.Truth.assertThat
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.presentation.contract.PlanContract
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PlanWeekNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = LocalDate.of(2026, 10, 26)
    private val state = mutableStateOf(PlanContract.State(today = today, selectedDay = today))

    @Test
    fun todayClickDuringFling_returnsToTodayEvenWhenAlreadySelected() {
        showScreen()
        startFling()

        compose.onNodeWithText("2026년 10월").performClick()
        settle()

        compose.runOnIdle { assertThat(state.value.selectedDay).isEqualTo(today) }
        compose.onNode(isSelected()).assertIsDisplayed()
    }

    @Test
    fun selectionDuringFling_keepsPagerOnSelectedWeekAfterLeavingSelection() {
        showScreen()
        startFling()

        compose.runOnIdle { state.value = state.value.copy(selectedIds = emptySet()) }
        settle()
        compose.onNode(isSelected()).assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(selectedIds = null) }
        compose.waitForIdle()
        compose.onNode(isSelected()).assertIsDisplayed()
        compose.runOnIdle { assertThat(state.value.selectedDay).isEqualTo(today) }
    }

    private fun showScreen() {
        compose.setContent {
            UntangleTheme {
                PlanScreen(state = state.value, onIntent = { intent ->
                    if (state.value.selectedIds == null) {
                        when (intent) {
                            is PlanContract.Intent.SelectDay -> state.value = state.value.copy(selectedDay = intent.day)
                            is PlanContract.Intent.ShowWeek -> {
                                val selectedMonday = state.value.selectedDay.minusDays(state.value.selectedDay.dayOfWeek.value - 1L)
                                if (selectedMonday != intent.monday) state.value = state.value.copy(selectedDay = intent.monday)
                            }
                            else -> Unit
                        }
                    }
                })
            }
        }
        compose.waitForIdle()
    }

    private fun startFling() {
        compose.mainClock.autoAdvance = false
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .performTouchInput { swipeLeft(durationMillis = 100) }
        compose.mainClock.advanceTimeByFrame()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(2_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }
}
