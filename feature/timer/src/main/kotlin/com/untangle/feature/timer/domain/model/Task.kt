package com.untangle.feature.timer.domain.model

import java.time.Instant

/** 타이머가 읽는 만큼만 담는다 — 메모와 알림 시각은 옮기지 않는다. */
internal data class Task(
    val id: String,
    val title: String,
    val subtasks: List<Subtask>,
    val estimatedMinutes: Int? = null,
    /** 설명용 샘플 할 일 — 분석 이벤트가 실제 할 일과 가르는 데 쓴다. */
    val isSample: Boolean = false,
)

internal data class Subtask(
    val id: String,
    val title: String,
    val isDone: Boolean,
    val focusedSeconds: Int = 0,
    val completedAt: Instant? = null,
)
