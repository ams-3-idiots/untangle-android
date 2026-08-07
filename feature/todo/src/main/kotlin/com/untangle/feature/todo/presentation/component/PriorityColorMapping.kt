package com.untangle.feature.todo.presentation.component

import com.untangle.core.designsystem.theme.PriorityColors
import com.untangle.core.designsystem.theme.UntangleColors
import com.untangle.feature.todo.domain.model.todo.Importance

internal fun UntangleColors.priority(importance: Importance): PriorityColors = when (importance) {
    Importance.HIGH -> priorityHigh
    Importance.MEDIUM -> priorityMedium
    Importance.LOW -> priorityLow
}
