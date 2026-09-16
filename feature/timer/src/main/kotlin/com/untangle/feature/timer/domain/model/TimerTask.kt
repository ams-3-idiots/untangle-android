package com.untangle.feature.timer.domain.model

/** 타이머가 읽는 만큼만 담는다 — 메모와 알림 시각은 옮기지 않는다. */
internal data class TimerTask(
    val id: String,
    val title: String,
    val subtasks: List<TimerSubtask>,
)

internal data class TimerSubtask(
    val id: String,
    val title: String,
    val isDone: Boolean,
)
