package com.untangle.feature.plan.domain.repository

import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

internal interface EventRepository {

    fun observeEvents(day: LocalDate): Flow<List<PlanCalendarEvent>>

    fun observeDaysWithEvents(from: LocalDate, to: LocalDate): Flow<Set<LocalDate>>
}
