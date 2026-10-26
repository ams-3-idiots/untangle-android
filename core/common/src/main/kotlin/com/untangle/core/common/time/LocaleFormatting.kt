package com.untangle.core.common.time

import android.content.Context
import android.icu.text.DateFormat
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.TimeZone
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

fun supportedAppLocale(locales: List<Locale>): Locale =
    locales.firstOrNull { it.language in setOf("en", "ko", "ja", "de", "es") } ?: Locale.ENGLISH

fun Context.appLocale(): Locale = resources.configuration.locales.let { locales ->
    supportedAppLocale(List(locales.size()) { locales[it] })
}

fun formatClock(time: LocalTime, locale: Locale): String =
    time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))

data class ClockFields(val is24Hour: Boolean, val meridiemFirst: Boolean, val padsHour: Boolean)

// formatClock과 같은 패턴에서 읽어야 시각 휠과 시각 라벨의 시간제·열 순서·시 자릿수가 갈라지지 않는다.
fun clockFields(locale: Locale): ClockFields {
    val pattern = DateTimeFormatterBuilder
        .getLocalizedDateTimePattern(null, FormatStyle.SHORT, IsoChronology.INSTANCE, locale)
        .replace(Regex("'[^']*'"), "")
    val hourAt = pattern.indexOfFirst { it in "HhKk" }
    val hour = pattern[hourAt]
    val meridiemAt = pattern.indexOf('a')
    return ClockFields(
        is24Hour = hour == 'H' || hour == 'k',
        meridiemFirst = meridiemAt in 0 until hourAt,
        padsHour = pattern.getOrNull(hourAt + 1) == hour,
    )
}

fun formatDate(date: LocalDate, skeleton: String, locale: Locale): String =
    DateFormat.getInstanceForSkeleton(skeleton, locale)
        .apply { timeZone = TimeZone.GMT_ZONE }
        .format(Date.from(date.atStartOfDay(ZoneOffset.UTC).toInstant()))

// 스켈레톤 "j"는 그 언어가 선호하는 시간제의 시 단위 표기다("2 PM"·"오후 2시"·"14 Uhr").
fun formatHour(hour: Int, locale: Locale): String =
    DateFormat.getInstanceForSkeleton("j", locale)
        .apply { timeZone = TimeZone.GMT_ZONE }
        .format(Date(TimeUnit.HOURS.toMillis(hour.toLong())))

fun formatDuration(minutes: Int, locale: Locale): String {
    val hours = minutes / 60
    val rest = minutes % 60
    val measures = buildList {
        if (hours > 0) add(Measure(hours, MeasureUnit.HOUR))
        if (rest > 0 || isEmpty()) add(Measure(rest, MeasureUnit.MINUTE))
    }
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).formatMeasures(*measures.toTypedArray())
}
