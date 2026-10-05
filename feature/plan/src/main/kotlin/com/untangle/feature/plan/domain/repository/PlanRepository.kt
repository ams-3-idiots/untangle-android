package com.untangle.feature.plan.domain.repository

import com.untangle.feature.plan.domain.model.PlanTask
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

internal interface PlanRepository {

    fun today(): LocalDate

    fun observeDay(day: LocalDate): Flow<List<PlanTask>>

    fun observeDaysWithTasks(from: LocalDate, to: LocalDate): Flow<Set<LocalDate>>

    suspend fun setDone(taskId: String, plannedFor: LocalDate, isDone: Boolean): Boolean
}
