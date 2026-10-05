package com.untangle.feature.plan.presentation.util

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

internal data class DateSheetDraft(
    val day: LocalDate?,
    val startTime: LocalTime?,
    val remindBeforeMinutes: Int?,
) {
    val canConfirm: Boolean get() = day != null

    // 지난 날은 처음 연 값으로만 day가 된다 — 그 날로 열린 초안은 확정할 수 있고, 벗어나면 돌아갈 수 없다.
    fun isSelectable(date: LocalDate, today: LocalDate): Boolean = !date.isBefore(today) || date == day

    fun pick(date: LocalDate, today: LocalDate): DateSheetDraft =
        if (isSelectable(date, today)) copy(day = date) else this

    fun setStartTime(time: LocalTime): DateSheetDraft = copy(startTime = time)

    fun clearStartTime(): DateSheetDraft = copy(startTime = null, remindBeforeMinutes = null)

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
