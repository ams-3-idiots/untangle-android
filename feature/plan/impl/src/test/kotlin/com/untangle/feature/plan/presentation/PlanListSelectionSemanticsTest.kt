package com.untangle.feature.plan.presentation

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.presentation.component.PlanListView
import com.untangle.feature.plan.presentation.contract.state.planListUiState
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
class PlanListSelectionSemanticsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun selectingCard_readsSelectionStateOnClickNode() {
        val day = LocalDate.of(2026, 10, 23)
        val list = planListUiState(day, listOf(task("a", day)), emptySet(), emptySet())
        val selected = mutableStateOf(emptySet<String>())
        compose.setContent {
            UntangleTheme {
                PlanListView(
                    list = list,
                    selectedIds = selected.value,
                    selectableIds = setOf("a"),
                    onToggleSelected = { id -> selected.value = selected.value + id },
                    onToggleSection = {},
                    onToggleDone = {},
                    onOpenTask = {},
                    onToggleExpanded = {},
                    onCheckSubtask = { _, _ -> },
                    onReorderAnytime = {},
                )
            }
        }
        val card = hasClickAction() and hasText("a")

        compose.onNode(card and hasStateDescription("선택 안 됨")).assertExists()
        compose.onNodeWithText("a").performClick()
        compose.onNode(card and hasStateDescription("선택됨")).assertExists()
    }

    @Test
    fun completingAnytimeCard_movesToDoneSectionWithoutDuplicateKey() {
        val day = LocalDate.of(2026, 10, 23)
        val list = mutableStateOf(planListUiState(day, listOf(task("a", day), task("b", day)), emptySet(), emptySet()))
        compose.setContent {
            UntangleTheme {
                PlanListView(
                    list = list.value,
                    selectedIds = null,
                    selectableIds = emptySet(),
                    onToggleSelected = {},
                    onToggleSection = {},
                    onToggleDone = {},
                    onOpenTask = {},
                    onToggleExpanded = {},
                    onCheckSubtask = { _, _ -> },
                    onReorderAnytime = {},
                )
            }
        }

        list.value = planListUiState(day, listOf(task("a", day, isDone = true), task("b", day)), emptySet(), emptySet())

        compose.onNodeWithText("a").assertExists()
        compose.onNodeWithText("b").assertExists()
    }

    private fun hasStateDescription(value: String) =
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value)

    private fun task(id: String, day: LocalDate, isDone: Boolean = false) = PlanTask(
        id = id,
        title = id,
        plannedFor = day,
        startTime = null,
        remindAt = null,
        estimatedMinutes = null,
        subtaskMinutesSum = 0,
        isSample = false,
        createdAt = "2026-10-01T00:00:00.000Z",
        droppedAt = null,
        isDone = isDone,
        importance = null,
        sortOrder = 1024,
        subtasks = emptyList(),
    )
}
