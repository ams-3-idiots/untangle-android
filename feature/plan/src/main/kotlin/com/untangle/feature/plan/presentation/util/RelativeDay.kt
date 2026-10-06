package com.untangle.feature.plan.presentation.util

import java.time.LocalDate

internal enum class RelativeDay { YESTERDAY, TODAY, TOMORROW }

internal fun relativeDay(day: LocalDate, today: LocalDate): RelativeDay? = when (day) {
    today.minusDays(1) -> RelativeDay.YESTERDAY
    today -> RelativeDay.TODAY
    today.plusDays(1) -> RelativeDay.TOMORROW
    else -> null
}
