package com.untangle.feature.chat.domain.model

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

// STRICT: SMART는 "24:00"을 다음 날 자정으로 받아들인다.
private val PLANNED_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT)

internal fun String?.toPlannedDateOrNull(): LocalDate? =
    this?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

internal fun String?.toPlannedTimeOrNull(): LocalTime? =
    this?.let { runCatching { LocalTime.parse(it, PLANNED_TIME_FORMAT) }.getOrNull() }

/** 저장된 큰 할 일의 자리 — [plannedFor]가 null이면 할 일 탭이다. */
internal data class TaskPlacement(
    val plannedFor: String?,
    val plannedTime: String?,
    val estimatedMinutes: Int?,
)
