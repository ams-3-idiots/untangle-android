package com.untangle.feature.plan.presentation.util

import java.time.LocalDate

internal enum class RelativeDay { YESTERDAY, TODAY, TOMORROW }

/** 이름이 없는 날은 null이고 칩은 월일로 적는다. */
internal fun relativeDay(day: LocalDate, today: LocalDate): RelativeDay? = when (day) {
    today.minusDays(1) -> RelativeDay.YESTERDAY
    today -> RelativeDay.TODAY
    today.plusDays(1) -> RelativeDay.TOMORROW
    else -> null
}
