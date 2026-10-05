package com.untangle.feature.plan.domain.repository

import com.untangle.feature.plan.domain.model.PlanStatusChange
import com.untangle.feature.plan.domain.model.PlanTask
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

internal interface PlanRepository {

    fun today(): LocalDate

    fun observeDay(day: LocalDate): Flow<List<PlanTask>>

    suspend fun setDone(taskId: String, plannedFor: LocalDate, isDone: Boolean): PlanStatusChange?
}
