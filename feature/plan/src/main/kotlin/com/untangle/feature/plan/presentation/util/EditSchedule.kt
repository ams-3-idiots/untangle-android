package com.untangle.feature.plan.presentation.util

import com.untangle.core.ui.component.ScheduleDraft
import com.untangle.feature.plan.domain.model.PlanTaskDetail

internal val PlanTaskDetail.schedule: ScheduleDraft
    get() = ScheduleDraft(day = plannedFor, startTime = startTime, remindAt = remindAt)

internal fun PlanTaskDetail.updateSchedule(change: (ScheduleDraft) -> ScheduleDraft): PlanTaskDetail =
    change(schedule).let { copy(plannedFor = it.day, startTime = it.startTime, remindAt = it.remindAt) }
