package com.untangle.feature.plan.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

internal data class PlanTaskSchedule(
    val id: String,
    val day: LocalDate?,
    val startTime: LocalTime?,
    val remindAt: Instant?,
)

internal data class PlanScheduleChange(val before: PlanTaskSchedule, val isReminderRejected: Boolean)
