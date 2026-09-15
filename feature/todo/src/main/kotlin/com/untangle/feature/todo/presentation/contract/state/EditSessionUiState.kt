package com.untangle.feature.todo.presentation.contract.state

import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoEditDraft
import com.untangle.feature.todo.domain.model.todo.toEditDraft

internal data class EditSessionUiState(
    val origin: Todo,
    val draft: TodoEditDraft,
    val isDiscardDialogVisible: Boolean = false,
) {

    val isDirty: Boolean get() = draft != origin.toEditDraft()
}
