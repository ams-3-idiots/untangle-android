package com.untangle.feature.chat.presentation.component

import com.untangle.core.designsystem.theme.PriorityColors
import com.untangle.core.designsystem.theme.UntangleColors
import com.untangle.feature.chat.domain.model.Importance

internal fun UntangleColors.priority(importance: Importance): PriorityColors = when (importance) {
    Importance.HIGH -> priorityHigh
    Importance.MEDIUM -> priorityMedium
    Importance.LOW -> priorityLow
}
