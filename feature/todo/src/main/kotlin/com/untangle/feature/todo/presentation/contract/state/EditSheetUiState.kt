package com.untangle.feature.todo.presentation.contract.state

import com.untangle.core.common.time.toWallClockTime
import com.untangle.feature.todo.domain.model.SubtaskDraft
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.model.TodoEditDraft

internal data class EditSheetUiState(
    val origin: Todo,
    val draft: TodoEditDraft,
    val isDiscardDialogVisible: Boolean = false,
) {

    val isDirty: Boolean get() = draft != origin.toEditDraft()
}

internal fun Todo.toEditDraft(): TodoEditDraft = TodoEditDraft(
    id = id,
    title = title,
    memo = memo.orEmpty(),
    estimatedMinutes = estimatedMinutes,
    remindAt = remindAt?.toWallClockTime(),
    isDone = status == TaskStatus.DONE,
    subtasks = subtasks.map {
        SubtaskDraft(localKey = it.id, remoteId = it.id, title = it.title, isDone = it.isDone)
    },
)
