package com.untangle.feature.plan.presentation.util

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

private const val DAYS_PER_WEEK = 7

// 로케일 WeekFields를 쓰지 않는다: 날짜 줄은 로케일과 무관하게 월요일에서 시작한다.
internal fun weekOf(day: LocalDate): List<LocalDate> {
    val monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return List(DAYS_PER_WEEK) { monday.plusDays(it.toLong()) }
}
