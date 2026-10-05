package com.untangle.feature.plan.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.presentation.timeline.BlockPlacement
import com.untangle.feature.plan.presentation.timeline.blockHeightDp
import com.untangle.feature.plan.presentation.timeline.blockTopDp
import com.untangle.feature.plan.presentation.timeline.placeBlocks
import com.untangle.feature.plan.presentation.timeline.showsSubtaskMeta
import java.time.LocalDate

internal interface PlanContract {
    data class State(
        val day: LocalDate,
        val tasks: List<PlanTask> = emptyList(),
        val savedScrollPx: Int? = null,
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
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data class DayLoaded(val day: LocalDate, val tasks: List<PlanTask>) : Event

        data class ScrollSaved(val px: Int) : Event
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
