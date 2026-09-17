package com.untangle.feature.timer.domain.model

import java.time.Instant

internal enum class TimerMode { POMODORO, BREAK }

internal enum class TimerPhase { READY, RUNNING, PAUSED, FINISHED, BREAK }

/**
 * 종료 시각을 단조 축으로 들고 있는 세션. 남은 시간을 매 초 빼지 않고 [remainingMillis]로 역산해
 * 틱을 놓쳐도 값이 어긋나지 않게 한다.
 */
internal data class TimerSession(
    val mode: TimerMode,
    val endsAtElapsed: Long,
    /** 정지 시점의 단조 시각; null = 진행 중. */
    val pausedAtElapsed: Long? = null,
    /** 정한 시간(밀리초 — 단조 축 값과 단위를 맞춘다); null = 시간 제한 없음. */
    val plannedMillis: Long?,
    /** 흐르고 있는 집중 구간; null = 남길 구간이 없다(휴식). */
    val segment: FocusSegment?,
)

internal fun TimerSession.remainingMillis(nowElapsed: Long): Long =
    (endsAtElapsed - (pausedAtElapsed ?: nowElapsed)).coerceAtLeast(0L)

internal val TimerSession.isPaused: Boolean get() = pausedAtElapsed != null

/** 정지한 만큼 종료 시각을 뒤로 밀어 정지 구간이 세션을 짧게 만들지 않게 한다. */
internal fun TimerSession.resumedAt(nowElapsed: Long): TimerSession {
    val pausedAt = pausedAtElapsed ?: return this
    return copy(
        endsAtElapsed = endsAtElapsed + (nowElapsed - pausedAt),
        pausedAtElapsed = null,
        segment = segment?.paused(pausedAt, nowElapsed),
    )
}

internal fun TimerSession.pausedAt(nowElapsed: Long): TimerSession =
    if (isPaused) this else copy(pausedAtElapsed = nowElapsed)

/**
 * 구간과 세션에 걸친 값을 합쳐 기록 한 행을 만든다 — 구간은 자기 창만 알고 모드·정한 시간은 세션에
 * 있다. [taskId]가 null이면 할 일 자신에게 귀속시킨다.
 */
internal fun TimerSession.segmentRecord(taskId: String?, atElapsed: Long, at: Instant): FocusRecord? {
    val segment = segment ?: return null
    val seconds = segment.secondsOrNull(atElapsed, pausedAtElapsed) ?: return null
    return FocusRecord(
        taskId = taskId ?: segment.rootTaskId,
        rootTaskId = segment.rootTaskId,
        startedAt = segment.startedAt,
        endedAt = at,
        seconds = seconds,
        mode = mode,
        sessionId = segment.sessionId,
    )
}

/** 확정 지점을 그 시각으로 옮긴다. 정지 시각은 그대로 둔다 — 구간이 자기 창으로 잘라서 센다. */
internal fun TimerSession.segmentConfirmedAt(atElapsed: Long, at: Instant): TimerSession =
    copy(segment = segment?.restartedAt(atElapsed, at))

/** 화면과 알림이 같은 상태 집합을 보고 그린다 — 상태는 세션에서 파생하고 필드로 들지 않는다. */
internal fun TimerSession?.phase(nowElapsed: Long): TimerPhase = when {
    this == null -> TimerPhase.READY
    mode == TimerMode.BREAK -> TimerPhase.BREAK
    isPaused -> TimerPhase.PAUSED
    remainingMillis(nowElapsed) == 0L -> TimerPhase.FINISHED
    else -> TimerPhase.RUNNING
}
