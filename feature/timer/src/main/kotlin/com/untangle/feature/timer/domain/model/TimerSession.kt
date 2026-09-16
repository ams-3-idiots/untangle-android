package com.untangle.feature.timer.domain.model

import java.time.Instant

internal enum class TimerMode { POMODORO, BREAK }

internal enum class TimerPhase { READY, RUNNING, PAUSED, FINISHED, BREAK }

/**
 * 종료 시각을 단조 축으로 들고 있는 세션. 남은 시간을 매 초 빼지 않고 [remainingMillis]로 역산해
 * 틱을 놓쳐도 값이 어긋나지 않게 한다.
 */
internal data class TimerSession(
    /** 세션마다 한 번 발급하고 복원을 넘어 유지한다 — 한 세션의 집중 구간들을 이 값으로 묶는다. */
    val id: String,
    val taskId: String,
    val mode: TimerMode,
    val endsAtElapsed: Long,
    /** 정지 시점의 단조 시각; null = 진행 중. */
    val pausedAtElapsed: Long? = null,
    val startedAt: Instant,
    /** 정한 시간(밀리초 — 단조 축 값과 단위를 맞춘다); null = 시간 제한 없음. */
    val plannedMillis: Long?,
)

internal fun TimerSession.remainingMillis(nowElapsed: Long): Long =
    (endsAtElapsed - (pausedAtElapsed ?: nowElapsed)).coerceAtLeast(0L)

internal val TimerSession.isPaused: Boolean get() = pausedAtElapsed != null

/** 정지한 만큼 종료 시각을 뒤로 밀어 정지 구간이 세션을 짧게 만들지 않게 한다. */
internal fun TimerSession.resumedAt(nowElapsed: Long): TimerSession {
    val pausedAt = pausedAtElapsed ?: return this
    return copy(endsAtElapsed = endsAtElapsed + (nowElapsed - pausedAt), pausedAtElapsed = null)
}

internal fun TimerSession.pausedAt(nowElapsed: Long): TimerSession =
    if (isPaused) this else copy(pausedAtElapsed = nowElapsed)

/** 화면과 알림이 같은 상태 집합을 보고 그린다 — 상태는 세션에서 파생하고 필드로 들지 않는다. */
internal fun TimerSession?.phase(nowElapsed: Long): TimerPhase = when {
    this == null -> TimerPhase.READY
    mode == TimerMode.BREAK -> TimerPhase.BREAK
    isPaused -> TimerPhase.PAUSED
    remainingMillis(nowElapsed) == 0L -> TimerPhase.FINISHED
    else -> TimerPhase.RUNNING
}
