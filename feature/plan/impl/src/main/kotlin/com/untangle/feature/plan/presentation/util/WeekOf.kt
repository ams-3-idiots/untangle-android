package com.untangle.feature.plan.presentation.util

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import com.untangle.core.common.time.supportedAppLocale

private const val DAYS_PER_WEEK = 7
internal const val WEEK_PAGE_COUNT = 10_000

private fun weekPageBase(locale: Locale): LocalDate =
    weekOf(LocalDate.of(1970, 1, 5), locale).first()

internal fun weekOf(day: LocalDate, locale: Locale = Locale.getDefault()): List<LocalDate> {
    val firstDay = WeekFields.of(supportedAppLocale(listOf(locale))).firstDayOfWeek
    val start = day.with(TemporalAdjusters.previousOrSame(firstDay))
    return List(DAYS_PER_WEEK) { start.plusDays(it.toLong()) }
}

internal fun weekPageOf(day: LocalDate, locale: Locale = Locale.getDefault()): Int =
    ChronoUnit.DAYS.between(weekPageBase(locale), day).floorDiv(DAYS_PER_WEEK).toInt()

internal fun startOfWeekPage(page: Int, locale: Locale = Locale.getDefault()): LocalDate =
    weekPageBase(locale).plusWeeks(page.toLong())
