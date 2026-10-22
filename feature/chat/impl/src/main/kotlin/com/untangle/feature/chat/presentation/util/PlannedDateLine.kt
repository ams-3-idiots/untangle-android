package com.untangle.feature.chat.presentation.util

import com.untangle.core.common.time.appLocale
import com.untangle.core.common.time.formatDate
import android.content.Context
import com.untangle.core.ui.component.clockLabel
import com.untangle.feature.chat.R
import com.untangle.feature.chat.domain.model.toPlannedDateOrNull
import com.untangle.feature.chat.domain.model.toPlannedTimeOrNull
import java.time.LocalDate

internal fun Context.plannedDateLabel(date: LocalDate, today: LocalDate): String {
    return formatDate(date, if (date.year == today.year) "MMMEd" else "yMMMEd", appLocale())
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
        else -> getString(R.string.chat_card_time_range, clockLabel(start), clockLabel(end))
    }
    return dateText to timeText
}
