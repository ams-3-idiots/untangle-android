package com.untangle.core.ui.component

import com.untangle.core.common.model.Importance
import com.untangle.core.designsystem.theme.PriorityColors
import com.untangle.core.designsystem.theme.UntangleColors

fun UntangleColors.priority(importance: Importance): PriorityColors = when (importance) {
    Importance.HIGH -> priorityHigh
    Importance.MEDIUM -> priorityMedium
    Importance.LOW -> priorityLow
}
