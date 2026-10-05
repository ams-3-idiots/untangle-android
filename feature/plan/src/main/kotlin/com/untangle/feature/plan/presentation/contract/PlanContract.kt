package com.untangle.feature.plan.presentation.contract

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import com.untangle.feature.plan.presentation.contract.state.PlanEditUiState
import com.untangle.feature.plan.presentation.util.BlockPlacement
import com.untangle.feature.plan.presentation.util.blockHeightDp
import com.untangle.feature.plan.presentation.util.blockTopDp
import com.untangle.feature.plan.presentation.util.placeBlocks
import com.untangle.feature.plan.presentation.util.showsSubtaskMeta
import java.time.LocalDate
import java.time.LocalTime

internal interface PlanContract {
    data class State(
        val day: LocalDate,
        val tasks: List<PlanTask> = emptyList(),
        val savedScrollPx: Int? = null,
        val edit: PlanEditUiState? = null,
    ) : BaseContract.State {
        val blocks: List<TimelineBlock> get() = placeBlocks(day, tasks).map { it.toTimelineBlock() }
    }

    data class TimelineBlock(
        val taskId: String,
        val title: String,
        val isDone: Boolean,
        val subtaskCount: Int,
        val completedSubtaskCount: Int,
        val topDp: Float,
        val heightDp: Float,
        val column: Int,
        val columnCount: Int,
        val showsSubtaskMeta: Boolean,
    )

    sealed interface Intent : BaseContract.Intent {
        data object Resumed : Intent

        data class ToggleDone(val taskId: String) : Intent

        data class SaveScroll(val px: Int) : Intent

        data class OpenTask(val id: String) : Intent

        data class DraftTitleChanged(val title: String) : Intent

        data class DraftMemoChanged(val memo: String) : Intent

        data class DraftMinutesChanged(val minutes: Int?) : Intent

        data class DraftReminderChanged(val at: LocalTime?) : Intent

        data object DraftToggleDone : Intent

        data class DraftAddSubtask(val title: String) : Intent

        data class DraftUpdateSubtaskTitle(val id: String, val title: String) : Intent

        data class DraftToggleSubtask(val id: String) : Intent

        data class DraftDeleteSubtask(val id: String) : Intent

        data object SaveEdit : Intent

        data object RequestCloseEdit : Intent

        /** 확인 없이 닫는다 — 되돌릴 값이 있는지 묻는 경로는 [RequestCloseEdit]다. */
        data object CloseEdit : Intent

        data object ConfirmDiscard : Intent

        data object DismissDiscardPrompt : Intent

        data object SplitTask : Intent

        data object StartFocusTimer : Intent

        data object DeleteFromEdit : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data class DayLoaded(val day: LocalDate, val tasks: List<PlanTask>) : Event

        data class ScrollSaved(val px: Int) : Event

        data class EditOpened(val edit: PlanEditUiState) : Event

        data object EditClosed : Event

        data class DraftChanged(val draft: PlanTaskDetail) : Event

        data object DiscardPromptOpened : Event

        data object DiscardPromptClosed : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        data class ShowMessage(val message: UiText) : SideEffect

        data class Navigate(val key: NavKey) : SideEffect
    }
}

private fun BlockPlacement.toTimelineBlock(): PlanContract.TimelineBlock {
    val heightDp = blockHeightDp(endMinute - startMinute)
    return PlanContract.TimelineBlock(
        taskId = task.id,
        title = task.title,
        isDone = task.isDone,
        subtaskCount = task.subtaskCount,
        completedSubtaskCount = task.completedSubtaskCount,
        topDp = blockTopDp(startMinute),
        heightDp = heightDp,
        column = column,
        columnCount = columnCount,
        showsSubtaskMeta = task.subtaskCount > 0 && showsSubtaskMeta(heightDp),
    )
}
