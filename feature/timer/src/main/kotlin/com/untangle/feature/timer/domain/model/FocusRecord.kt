package com.untangle.feature.timer.domain.model

import java.time.Instant

/** 행 id와 생성 시각은 담지 않는다 — 저장하는 쪽이 만든다. */
internal data class FocusRecord(
    val taskId: String,
    val rootTaskId: String,
    val startedAt: Instant,
    val endedAt: Instant,
    /** 정지 구간을 뺀 실제 집중 초 — [endedAt] - [startedAt] 과 같지 않을 수 있다. */
    val seconds: Int,
    val mode: TimerMode,
    val sessionId: String,
    /** 정한 시간(초); null = 시간 제한 없음. */
    val plannedSeconds: Int?,
)
