package com.untangle.feature.todo.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.untangle.core.ui.component.AddTaskSheet

@Composable
internal fun AddTodoSheet(
    onSubmit: (title: String, minutes: Int?, memo: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var minutesDraft by rememberSaveable { mutableStateOf<Int?>(15) }
    AddTaskSheet(
        minutes = minutesDraft,
        onMinutesChange = { minutesDraft = it },
        onSubmit = { title, memo -> onSubmit(title, minutesDraft, memo) },
        onDismiss = onDismiss,
        showSubmitButton = false,
    )
}
