package com.untangle.feature.plan.presentation.contract.state

import com.untangle.feature.plan.presentation.util.RelativeDay
import com.untangle.feature.plan.presentation.util.relativeDay
import java.time.LocalDate
import java.time.LocalTime

/** [today]는 시트를 연 시점의 값이다. 열린 채 자정을 넘겨도 칩이 흔들리지 않는다. */
internal data class PlanAddUiState(
    val day: LocalDate,
    val today: LocalDate,
    val startTime: LocalTime? = null,
    val remindBeforeMinutes: Int? = null,
    val estimatedMinutes: Int? = 15,
) {
    val relativeDay: RelativeDay? get() = relativeDay(day, today)
}
