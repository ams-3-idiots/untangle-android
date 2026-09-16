package com.untangle.feature.timer.domain.model

import java.time.Instant

internal enum class TimerMode { POMODORO, BREAK }

internal enum class TimerPhase { READY, RUNNING, PAUSED, FINISHED, BREAK }

private const val MILLIS_PER_SECOND = 1_000L

/** 1분이 되지 않는 구간은 남기지 않는다. */
private const val MIN_SEGMENT_SECONDS = 60

/**
 * 종료 시각을 단조 축으로 들고 있는 세션. 남은 시간을 매 초 빼지 않고 [remainingMillis]로 역산해
 * 틱을 놓쳐도 값이 어긋나지 않게 한다.
 */
internal data class TimerSession(
    /** 세션마다 한 번 발급한다 — 한 세션의 집중 구간들을 이 값으로 묶는다. */
    val id: String,
    val taskId: String,
    val mode: TimerMode,
    val endsAtElapsed: Long,
    /** 직전 확정 지점의 단조 시각 — 첫 구간은 세션을 시작한 시각부터 잰다. */
    val segmentStartedAtElapsed: Long,
    /** 정지 시점의 단조 시각; null = 진행 중. */
    val pausedAtElapsed: Long? = null,
    /** 이 구간 안에서 정지로 멈춰 있던 누적. 구간을 확정할 때 0으로 돌아간다. */
    val pausedInSegmentMillis: Long = 0L,
    val startedAt: Instant,
    /** [segmentStartedAtElapsed]의 벽시계 값 — 기록에 적는 축이 단조 축과 다르다. */
    val segmentStartedAt: Instant = startedAt,
    /** 정한 시간(밀리초 — 단조 축 값과 단위를 맞춘다); null = 시간 제한 없음. */
    val plannedMillis: Long?,
)

internal fun TimerSession.remainingMillis(nowElapsed: Long): Long =
    (endsAtElapsed - (pausedAtElapsed ?: nowElapsed)).coerceAtLeast(0L)

internal val TimerSession.isPaused: Boolean get() = pausedAtElapsed != null

/** 정지한 만큼 종료 시각을 뒤로 밀어 정지 구간이 세션을 짧게 만들지 않게 한다. */
internal fun TimerSession.resumedAt(nowElapsed: Long): TimerSession {
    val pausedAt = pausedAtElapsed ?: return this
    val pausedMillis = nowElapsed - pausedAt
    return copy(
        endsAtElapsed = endsAtElapsed + pausedMillis,
        pausedAtElapsed = null,
        pausedInSegmentMillis = pausedInSegmentMillis + pausedMillis,
    )
}

internal fun TimerSession.pausedAt(nowElapsed: Long): TimerSession =
    if (isPaused) this else copy(pausedAtElapsed = nowElapsed)

/** 흐른 시간에서 이 구간 안의 정지 시간을 뺀 값 — 확정 시점에 정지 중이면 그 정지분도 뺀다. */
internal fun TimerSession.segmentSeconds(atElapsed: Long): Int {
    val pausedNow = pausedAtElapsed?.let { atElapsed - it } ?: 0L
    val millis = atElapsed - segmentStartedAtElapsed - pausedInSegmentMillis - pausedNow
    return (millis.coerceAtLeast(0L) / MILLIS_PER_SECOND).toInt()
}

/** 휴식은 집중한 시간이 아니고 1분 미만 구간은 남기지 않는다 — 둘 다 null이다. */
internal fun TimerSession.segmentRecord(taskId: String, atElapsed: Long, at: Instant): FocusRecord? {
    if (mode == TimerMode.BREAK) return null
    val seconds = segmentSeconds(atElapsed)
    if (seconds < MIN_SEGMENT_SECONDS) return null
    return FocusRecord(
        taskId = taskId,
        rootTaskId = this.taskId,
        startedAt = segmentStartedAt,
        endedAt = at,
        seconds = seconds,
        mode = mode,
        sessionId = id,
        plannedSeconds = plannedMillis?.let { (it / MILLIS_PER_SECOND).toInt() },
    )
}

/**
 * 확정 지점을 그 시각으로 옮긴다. 정지 중에 확정하면 [pausedAtElapsed]도 그 시각으로 맞춰,
 * 이미 지난 정지분이 다음 구간에서 한 번 더 빠지지 않게 한다.
 */
internal fun TimerSession.segmentConfirmedAt(atElapsed: Long, at: Instant): TimerSession = copy(
    segmentStartedAtElapsed = atElapsed,
    segmentStartedAt = at,
    pausedInSegmentMillis = 0L,
    pausedAtElapsed = if (isPaused) atElapsed else null,
)

/** 화면과 알림이 같은 상태 집합을 보고 그린다 — 상태는 세션에서 파생하고 필드로 들지 않는다. */
internal fun TimerSession?.phase(nowElapsed: Long): TimerPhase = when {
    this == null -> TimerPhase.READY
    mode == TimerMode.BREAK -> TimerPhase.BREAK
    isPaused -> TimerPhase.PAUSED
    remainingMillis(nowElapsed) == 0L -> TimerPhase.FINISHED
    else -> TimerPhase.RUNNING
}
