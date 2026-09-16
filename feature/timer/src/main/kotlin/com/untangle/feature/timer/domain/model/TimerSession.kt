package com.untangle.feature.timer.domain.model

import java.time.Instant

internal enum class TimerMode { POMODORO, BREAK }

/**
 * 종료 시각을 단조 축으로 들고 있는 세션. 남은 시간을 매 초 빼지 않고 [remainingMillis]로 역산해
 * 틱을 놓쳐도 값이 어긋나지 않게 한다.
 */
internal data class TimerSession(
    val taskId: String,
    val mode: TimerMode,
    val endsAtElapsed: Long,
    /** 정지 시점의 단조 시각; null = 진행 중. */
    val pausedAtElapsed: Long? = null,
    val startedAt: Instant,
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
