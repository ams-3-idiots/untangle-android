package com.untangle.feature.todo.presentation.contract.state

import com.untangle.feature.todo.domain.model.SubtaskDraft
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.model.TodoEditDraft
import com.untangle.feature.todo.presentation.component.toReminderTime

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
    remindAt = remindAt?.toReminderTime(),
    isDone = status == TaskStatus.DONE,
    subtasks = subtasks.map {
        SubtaskDraft(localKey = it.id, remoteId = it.id, title = it.title, isDone = it.isDone)
    },
)
