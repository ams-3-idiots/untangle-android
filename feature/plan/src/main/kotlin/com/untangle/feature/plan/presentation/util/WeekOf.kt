package com.untangle.feature.plan.presentation.util

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

private const val DAYS_PER_WEEK = 7

internal const val WEEK_PAGE_COUNT = 10_000

// 에포크 이후 첫 월요일에서 센 주 수라 오늘에 기대지 않는다 — 자정을 넘겨 이번 주가 바뀌어도 페이지가 밀리지 않는다.
private val WeekPageBase: LocalDate = LocalDate.of(1970, 1, 5)

// 로케일 WeekFields를 쓰지 않는다: 날짜 줄은 로케일과 무관하게 월요일에서 시작한다.
internal fun weekOf(day: LocalDate): List<LocalDate> {
    val monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return List(DAYS_PER_WEEK) { monday.plusDays(it.toLong()) }
}

internal fun weekPageOf(day: LocalDate): Int =
    ChronoUnit.DAYS.between(WeekPageBase, day).floorDiv(DAYS_PER_WEEK).toInt()

internal fun mondayOfWeekPage(page: Int): LocalDate = WeekPageBase.plusWeeks(page.toLong())
