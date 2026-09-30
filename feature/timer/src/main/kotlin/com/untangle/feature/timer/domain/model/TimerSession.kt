package com.untangle.feature.timer.domain.model

import java.time.Instant

private const val MILLIS_PER_SECOND = 1_000L

internal enum class TimerMode { POMODORO, STOPWATCH, BREAK }

internal enum class TimerPhase { READY, RUNNING, PAUSED, FINISHED, BREAK }

/**
 * 기준점을 단조 축으로 들고 있는 세션. 흐른 시간을 매 초 더하거나 빼지 않고 기준점에서 역산해 틱을
 * 놓쳐도 값이 어긋나지 않게 한다.
 */
internal data class TimerSession(
    val mode: TimerMode,
    /**
     * 단조 축의 기준점 — 끝이 정해진 세션은 끝나는 시각, 스톱워치는 시작한 시각이다. 한 필드가 둘을
     * 담는 것은 정지가 이 값을 미는 방식이 같기 때문이고(재개하면 멈춰 있던 만큼 뒤로 민다),
     * 방향만 갈린다.
     */
    val anchorElapsed: Long,
    /** 정지 시점의 단조 시각; null = 진행 중. */
    val pausedAtElapsed: Long? = null,
    /** 정한 시간(밀리초 — 단조 축 값과 단위를 맞춘다); null = 끝이 정해지지 않은 세션(스톱워치). */
    val plannedMillis: Long?,
    /** 흐르고 있는 집중 구간; null = 남길 구간이 없다(휴식). */
    val segment: FocusSegment?,
)

/** 끝이 정해진 세션(포모·휴식)만 답한다 — 스톱워치의 기준점은 뒤가 아니라 앞에 있다. */
internal fun TimerSession.remainingMillis(nowElapsed: Long): Long =
    (anchorElapsed - (pausedAtElapsed ?: nowElapsed)).coerceAtLeast(0L)

/** 스톱워치만 답한다 — 정지분은 기준점이 밀려 이미 빠져 있다. */
internal fun TimerSession.elapsedMillis(nowElapsed: Long): Long =
    ((pausedAtElapsed ?: nowElapsed) - anchorElapsed).coerceAtLeast(0L)

/**
 * 화면과 알림이 함께 보는 숫자. 끝이 정해진 세션은 남은 시간을 올리고(마지막 1초가 00:00으로 보이면
 * 아직 남은 시간을 끝난 것으로 읽는다) 스톱워치는 흐른 시간을 내린다(시작하자마자 00:01이 되지 않는다).
 */
internal fun TimerSession.displaySeconds(nowElapsed: Long): Long =
    if (plannedMillis == null) {
        elapsedMillis(nowElapsed) / MILLIS_PER_SECOND
    } else {
        (remainingMillis(nowElapsed) + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
    }

internal val TimerSession.isPaused: Boolean get() = pausedAtElapsed != null

/** 정지한 만큼 기준점을 뒤로 밀어 정지 구간이 세션의 시간에 섞이지 않게 한다. */
internal fun TimerSession.resumedAt(nowElapsed: Long): TimerSession {
    val pausedAt = pausedAtElapsed ?: return this
    return copy(
        anchorElapsed = anchorElapsed + (nowElapsed - pausedAt),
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
        isSample = segment.isSample,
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
    // 끝이 정해지지 않은 세션에는 완료로 가는 전이가 없다.
    plannedMillis == null -> TimerPhase.RUNNING
    remainingMillis(nowElapsed) == 0L -> TimerPhase.FINISHED
    else -> TimerPhase.RUNNING
}
