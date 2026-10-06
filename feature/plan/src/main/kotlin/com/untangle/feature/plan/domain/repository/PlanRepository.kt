package com.untangle.feature.plan.domain.repository

import com.untangle.feature.plan.domain.model.AddedPlanTask
import com.untangle.feature.plan.domain.model.PlanTask
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow

internal interface PlanRepository {

    fun today(): LocalDate

    /** 상위 할 일은 할 일 탭 순서(활성 → 완료)로 낸다. 언제든지 줄이 이 순서를 그대로 쓴다. */
    fun observeDay(day: LocalDate): Flow<List<PlanTask>>

    fun observeDaysWithTasks(from: LocalDate, to: LocalDate): Flow<Set<LocalDate>>

    suspend fun setDone(taskId: String, plannedFor: LocalDate, isDone: Boolean): Boolean

    suspend fun addTask(
        title: String,
        memo: String?,
        day: LocalDate,
        startTime: LocalTime?,
        estimatedMinutes: Int?,
        remindAt: Instant?,
    ): AddedPlanTask

    fun observeAnytimeCollapsed(): Flow<Boolean>

    suspend fun setAnytimeCollapsed(collapsed: Boolean)
}
