package com.untangle.feature.todo.presentation.util

import com.untangle.core.ui.component.ScheduleDraft
import com.untangle.feature.todo.domain.model.Todo

internal val Todo.schedule: ScheduleDraft
    get() = ScheduleDraft(day = plannedFor, startTime = startTime, remindAt = remindAt)

internal fun Todo.updateSchedule(change: (ScheduleDraft) -> ScheduleDraft): Todo =
    change(schedule).let { copy(plannedFor = it.day, startTime = it.startTime, remindAt = it.remindAt) }
