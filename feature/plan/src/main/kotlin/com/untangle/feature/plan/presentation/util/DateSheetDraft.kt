package com.untangle.feature.plan.presentation.util

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

internal data class DateSheetDraft(
    val day: LocalDate?,
    val startTime: LocalTime?,
    val remindBeforeMinutes: Int?,
) {
    val canConfirm: Boolean get() = day != null

    // 이번 주 줄에서 지난 날을 고른 채 입력 시트를 열면 초안이 그 날로 열린다 — 그 날은 유지할 수 있고, 벗어나면 돌아갈 수 없다.
    fun isSelectable(date: LocalDate, today: LocalDate): Boolean = !date.isBefore(today) || date == day

    fun pick(date: LocalDate, today: LocalDate): DateSheetDraft =
        if (isSelectable(date, today)) copy(day = date) else this

    fun setStartTime(time: LocalTime): DateSheetDraft = copy(startTime = time)

    fun clearStartTime(): DateSheetDraft = copy(startTime = null, remindBeforeMinutes = null)

    fun setRemindBefore(minutes: Int?): DateSheetDraft =
        if (startTime == null) this else copy(remindBeforeMinutes = minutes)

    companion object {
        val Saver: Saver<DateSheetDraft, Any> = listSaver<DateSheetDraft, Any?>(
            save = { listOf(it.day?.toEpochDay(), it.startTime?.toSecondOfDay(), it.remindBeforeMinutes) },
            restore = { saved ->
                DateSheetDraft(
                    day = (saved[0] as Long?)?.let(LocalDate::ofEpochDay),
                    startTime = (saved[1] as Int?)?.let { LocalTime.ofSecondOfDay(it.toLong()) },
                    remindBeforeMinutes = saved[2] as Int?,
                )
            },
        )
    }
}

internal fun nextWeekStart(today: LocalDate): LocalDate = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))

internal enum class ReminderOption(val minutesBefore: Int?) {
    NONE(null),
    ON_TIME(0),
    BEFORE_5(5),
    BEFORE_30(30),
    BEFORE_60(60),
    DAY_BEFORE(1440),
    CUSTOM(null),
}

internal fun reminderOptionOf(minutesBefore: Int?): ReminderOption? = when {
    minutesBefore == null -> ReminderOption.NONE
    minutesBefore !in 0..1440 -> null
    else -> ReminderOption.entries.firstOrNull { it.minutesBefore == minutesBefore } ?: ReminderOption.CUSTOM
}

internal fun minutesBefore(startAt: Instant, remindAt: Instant): Int =
    Duration.between(remindAt.truncatedTo(ChronoUnit.MINUTES), startAt).toMinutes().toInt()
