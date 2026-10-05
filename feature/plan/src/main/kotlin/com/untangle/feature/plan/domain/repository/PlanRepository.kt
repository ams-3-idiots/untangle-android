package com.untangle.feature.plan.domain.repository

import com.untangle.feature.plan.domain.model.PlanTask
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow

internal interface PlanRepository {

    fun today(): LocalDate

    fun observeDay(day: LocalDate): Flow<List<PlanTask>>

    suspend fun setDone(taskId: String, plannedFor: LocalDate, isDone: Boolean): Boolean

    suspend fun addTask(
        title: String,
        memo: String?,
        day: LocalDate,
        startTime: LocalTime?,
        estimatedMinutes: Int?,
        remindAt: Instant?,
    ): AddedPlanTask
}

internal data class AddedPlanTask(val id: String, val isReminderRejected: Boolean)
