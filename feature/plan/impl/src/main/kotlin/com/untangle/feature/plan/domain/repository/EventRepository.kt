package com.untangle.feature.plan.domain.repository

import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import com.untangle.feature.plan.domain.model.PlanCalendarEventRef
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

internal interface EventRepository {

    fun observeEvents(day: LocalDate): Flow<List<PlanCalendarEvent>>

    fun observeDaysWithEvents(from: LocalDate, to: LocalDate): Flow<Set<LocalDate>>

    /** 기기 캘린더의 그 회차에 시작과 끝만 쓰고 사본 표는 고치지 않는다. 쓴 회차를 돌려준다(반복 회차를 처음 고치면 새 예외 회차다). */
    suspend fun setEventTime(ref: PlanCalendarEventRef, beginMillis: Long, endMillis: Long): PlanCalendarEventRef
}
