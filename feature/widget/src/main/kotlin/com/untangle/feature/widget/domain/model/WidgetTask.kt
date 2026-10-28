package com.untangle.feature.widget.domain.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

internal const val STATUS_ACTIVE = "active"
internal const val STATUS_DONE = "done"

/** 소요시간이 없으면(0 포함) 60분으로 본다. 하위 할 일의 소요시간은 보지 않는다. */
private const val DEFAULT_DURATION_MINUTES = 60L

internal data class WidgetTask(
    val id: String,
    val title: String,
    val startTime: LocalTime?,
    val isSample: Boolean = false,
    val estimatedMinutes: Int? = null,
) {
    /** 시작 시각이 없으면 끝도 없다 — 그 행은 하루 내내 남는다. 벽시계 시각으로 비교한다. */
    fun endOn(day: LocalDate): LocalDateTime? {
        val minutes = estimatedMinutes?.takeIf { it > 0 }?.toLong() ?: DEFAULT_DURATION_MINUTES
        return startTime?.let { day.atTime(it).plusMinutes(minutes) }
    }
}
