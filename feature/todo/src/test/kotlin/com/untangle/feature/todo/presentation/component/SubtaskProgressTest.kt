package com.untangle.feature.todo.presentation.component

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.subtask
import org.junit.Test

/**
 * Pure presentation roll-up helpers derived from a parent's `List<Subtask>` (#108 moved these out of
 * `domain/`): `progress()`, `SubtaskProgress.fraction`, `remainingMinutes()`. No mocks — the helpers
 * are `internal` in this same package. (`nextActiveTitle()` went away with the "다음 작업 ▸" row, #133.)
 */
class SubtaskProgressTest {

    // ---- List<Subtask>.progress() ----

    @Test
    fun progress_emptyList_isNull() {
        assertThat(emptyList<com.untangle.feature.todo.domain.model.todo.Subtask>().progress()).isNull()
    }

    @Test
    fun progress_countsDoneAgainstTotal() {
        val subtasks = listOf(
            subtask(id = "a", isDone = true),
            subtask(id = "b", isDone = false),
            subtask(id = "c", isDone = true),
        )
        val progress = subtasks.progress()
        assertThat(progress).isEqualTo(SubtaskProgress(done = 2, total = 3))
    }

    @Test
    fun progress_allActive_doneIsZero() {
        val subtasks = listOf(subtask(id = "a", isDone = false), subtask(id = "b", isDone = false))
        assertThat(subtasks.progress()).isEqualTo(SubtaskProgress(done = 0, total = 2))
    }

    @Test
    fun progress_allDone_doneEqualsTotal() {
        val subtasks = listOf(subtask(id = "a", isDone = true), subtask(id = "b", isDone = true))
        assertThat(subtasks.progress()).isEqualTo(SubtaskProgress(done = 2, total = 2))
    }

    // ---- SubtaskProgress.fraction ----

    @Test
    fun fraction_computesDoneOverTotal() {
        assertThat(SubtaskProgress(done = 1, total = 2).fraction).isEqualTo(0.5f)
        assertThat(SubtaskProgress(done = 3, total = 4).fraction).isEqualTo(0.75f)
        assertThat(SubtaskProgress(done = 2, total = 2).fraction).isEqualTo(1f)
        assertThat(SubtaskProgress(done = 0, total = 5).fraction).isEqualTo(0f)
    }

    @Test
    fun fraction_totalZeroOrNegative_isGuardedToZero() {
        assertThat(SubtaskProgress(done = 0, total = 0).fraction).isEqualTo(0f)
        // done > 0 with a non-positive total must not divide — the `total <= 0` guard returns 0f.
        assertThat(SubtaskProgress(done = 5, total = 0).fraction).isEqualTo(0f)
        assertThat(SubtaskProgress(done = 1, total = -1).fraction).isEqualTo(0f)
    }

    // ---- List<Subtask>.remainingMinutes(parentEstimate) ----

    @Test
    fun remaining_parentEstimate_subtractsDoneChildren() {
        val subtasks = listOf(
            subtask(id = "a", isDone = true, estimatedMinutes = 30),
            subtask(id = "b", isDone = false, estimatedMinutes = 20),
            subtask(id = "c", isDone = false, estimatedMinutes = 40),
        )
        assertThat(subtasks.remainingMinutes(parentEstimate = 90)).isEqualTo(60)
    }

    @Test
    fun remaining_noParentEstimate_fallsBackToChildSubtotal() {
        val subtasks = listOf(
            subtask(id = "a", isDone = true, estimatedMinutes = 30),
            subtask(id = "b", isDone = false, estimatedMinutes = 20),
        )
        assertThat(subtasks.remainingMinutes(parentEstimate = null)).isEqualTo(20)
    }

    @Test
    fun remaining_doneExceedsParentEstimate_clampsToZero() {
        val subtasks = listOf(
            subtask(id = "a", isDone = true, estimatedMinutes = 20),
            subtask(id = "b", isDone = true, estimatedMinutes = 20),
        )
        assertThat(subtasks.remainingMinutes(parentEstimate = 30)).isEqualTo(0)
    }

    @Test
    fun remaining_childrenWithoutEstimates_leaveParentTotalIntact() {
        val subtasks = listOf(
            subtask(id = "a", isDone = true),
            subtask(id = "b", isDone = false),
        )
        assertThat(subtasks.remainingMinutes(parentEstimate = 90)).isEqualTo(90)
    }

    @Test
    fun remaining_noParentEstimate_andChildrenWithoutEstimates_isNull() {
        val subtasks = listOf(subtask(id = "a", isDone = true), subtask(id = "b", isDone = false))
        assertThat(subtasks.remainingMinutes(parentEstimate = null)).isNull()
    }

    @Test
    fun remaining_emptyList_returnsParentEstimateOrNull() {
        val subtasks = emptyList<Subtask>()
        assertThat(subtasks.remainingMinutes(parentEstimate = 90)).isEqualTo(90)
        assertThat(subtasks.remainingMinutes(parentEstimate = null)).isNull()
    }
}
