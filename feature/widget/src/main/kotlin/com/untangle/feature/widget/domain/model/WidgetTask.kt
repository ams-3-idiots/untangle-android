package com.untangle.feature.widget.domain.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

internal const val STATUS_ACTIVE = "active"
internal const val STATUS_DONE = "done"

private const val DEFAULT_DURATION_MINUTES = 60L

internal data class WidgetTask(
    val id: String,
    val title: String,
    val startTime: LocalTime?,
    val isSample: Boolean = false,
    val estimatedMinutes: Int? = null,
) {
    fun endOn(day: LocalDate): LocalDateTime? {
        val minutes = estimatedMinutes?.takeIf { it > 0 }?.toLong() ?: DEFAULT_DURATION_MINUTES
        return startTime?.let { day.atTime(it).plusMinutes(minutes) }
    }
}
