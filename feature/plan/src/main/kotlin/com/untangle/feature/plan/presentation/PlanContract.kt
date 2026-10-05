package com.untangle.feature.plan.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.presentation.contract.state.PlanAddUiState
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
        val add: PlanAddUiState? = null,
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

        data object OpenAdd : Intent

        data object CloseAdd : Intent

        data class ChangeAddMinutes(val minutes: Int?) : Intent

        data class SubmitAdd(val title: String, val memo: String?) : Intent

        data class ConfirmAddSchedule(val day: LocalDate, val startTime: LocalTime?) : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data class DayLoaded(val day: LocalDate, val tasks: List<PlanTask>) : Event

        data class ScrollSaved(val px: Int) : Event

        data class AddOpened(val add: PlanAddUiState) : Event

        data object AddClosed : Event

        data class AddMinutesChanged(val minutes: Int?) : Event

        data class AddScheduleChanged(val day: LocalDate, val startTime: LocalTime?) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        data class ShowMessage(val message: UiText) : SideEffect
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
