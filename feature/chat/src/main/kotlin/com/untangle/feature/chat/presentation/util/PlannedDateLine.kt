package com.untangle.feature.chat.presentation.util

import android.content.Context
import com.untangle.core.ui.component.clockHour12
import com.untangle.core.ui.component.clockLabel
import com.untangle.core.ui.component.isAfternoon
import com.untangle.core.ui.component.labelRes
import com.untangle.feature.chat.R
import com.untangle.feature.chat.domain.model.toPlannedDateOrNull
import com.untangle.feature.chat.domain.model.toPlannedTimeOrNull
import java.time.LocalDate

internal fun Context.plannedDateLabel(date: LocalDate, today: LocalDate): String {
    val weekday = getString(date.dayOfWeek.labelRes())
    return if (date.year == today.year) {
        getString(R.string.chat_card_date_month_day, date.monthValue, date.dayOfMonth, weekday)
    } else {
        getString(R.string.chat_card_date_year_month_day, date.year, date.monthValue, date.dayOfMonth, weekday)
    }
}

internal fun Context.plannedDateLine(
    plannedFor: String?,
    plannedTime: String?,
    estimatedMinutes: Int?,
    today: LocalDate,
): Pair<String, String?>? {
    val date = plannedFor.toPlannedDateOrNull() ?: return null
    val dateText = plannedDateLabel(date, today)
    val start = plannedTime.toPlannedTimeOrNull() ?: return dateText to null
    val end = estimatedMinutes?.takeIf { it > 0 }?.let { start.plusMinutes(it.toLong()) }
    val timeText = when {
        end == null -> clockLabel(start)
        isAfternoon(end) == isAfternoon(start) -> getString(
            R.string.chat_card_time_range,
            clockLabel(start),
            getString(R.string.chat_card_time_range_end_same_meridiem, clockHour12(end), end.minute),
        )
        else -> getString(R.string.chat_card_time_range, clockLabel(start), clockLabel(end))
    }
    return dateText to timeText
}
