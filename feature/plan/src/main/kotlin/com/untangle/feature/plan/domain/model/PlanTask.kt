package com.untangle.feature.plan.domain.model

import java.time.LocalDate
import java.time.LocalTime

internal data class PlanTask(
    val id: String,
    val title: String,
    val plannedFor: LocalDate,
    val startTime: LocalTime?,
    // 화면에서만 쓰는 블록 길이다. 저장하지 않으며 원본은 estimatedMinutes다.
    val blockMinutes: Int,
    val estimatedMinutes: Int?,
    val isSample: Boolean,
    // 고정 폭 UTC ISO 문자열이라 사전순이 곧 만든 순서다.
    val createdAt: String,
    val isDone: Boolean,
    val subtaskCount: Int,
    val completedSubtaskCount: Int,
)
