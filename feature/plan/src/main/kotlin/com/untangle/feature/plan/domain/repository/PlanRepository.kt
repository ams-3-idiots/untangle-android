package com.untangle.feature.plan.domain.repository

import com.untangle.feature.plan.domain.model.AddedPlanTask
import com.untangle.feature.plan.domain.model.PlanTask
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow

internal interface PlanRepository {

    fun today(): LocalDate

    fun observeDay(day: LocalDate): Flow<List<PlanTask>>

    suspend fun setDone(taskId: String, plannedFor: LocalDate, isDone: Boolean): Boolean

    /**
     * 날짜·시각·소요시간·알림을 한 트랜잭션으로 쓴다. [remindAt]이 지난 시각이면 알림만 빼고 할 일은
     * 만든다. 제목·메모의 앞뒤 공백은 걷고 공백뿐인 메모는 null로 저장한다.
     */
    suspend fun addTask(
        title: String,
        memo: String?,
        day: LocalDate,
        startTime: LocalTime?,
        estimatedMinutes: Int?,
        remindAt: Instant?,
    ): AddedPlanTask
}
