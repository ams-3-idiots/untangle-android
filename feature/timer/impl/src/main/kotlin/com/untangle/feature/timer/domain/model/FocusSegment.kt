package com.untangle.feature.timer.domain.model

import java.time.Instant

private const val MILLIS_PER_SECOND = 1_000L

/** 1분이 되지 않는 구간은 남기지 않는다. */
private const val MIN_SEGMENT_SECONDS = 60

/**
 * 직전 확정 지점부터 흐르고 있는 집중 구간. 초는 단조 축으로 재고 기록에 적는 시각은 벽시계 축이라
 * 두 축을 함께 든다. 정지 시각은 담지 않는다 — 그것은 타이머가 쥐고 있고 이 구간은 자기 창으로
 * 잘라서만 본다.
 */
internal data class FocusSegment(
    /** 한 세션에서 나온 구간들을 묶는 값. */
    val sessionId: String,
    /** 세션이 걸린 할 일 — 구간이 하위 작업에 귀속되어도 뿌리는 이 값이다. */
    val rootTaskId: String,
    val startedAtElapsed: Long,
    /** [startedAtElapsed]의 벽시계 값. */
    val startedAt: Instant,
    /** 이 구간 안에서 정지로 멈춰 있던 누적. */
    val pausedMillis: Long = 0L,
    /** 시작 시점의 값을 든다 — 이벤트 시점에 다시 읽으면 삭제된 행에서 조용히 false가 된다. */
    val isSample: Boolean = false,
)

/** 정지로 멈춰 있던 만큼을 이 구간에서 뺄 몫에 더한다. */
internal fun FocusSegment.paused(pausedAtElapsed: Long, atElapsed: Long): FocusSegment =
    copy(pausedMillis = pausedMillis + pausedSince(pausedAtElapsed, atElapsed))

/** 흐른 시간에서 정지분을 뺀 값 — [pausedAtElapsed]가 있으면 아직 멈춰 있는 몫도 뺀다. */
internal fun FocusSegment.seconds(atElapsed: Long, pausedAtElapsed: Long?): Int {
    val pausedNow = pausedAtElapsed?.let { pausedSince(it, atElapsed) } ?: 0L
    val millis = atElapsed - startedAtElapsed - pausedMillis - pausedNow
    return (millis.coerceAtLeast(0L) / MILLIS_PER_SECOND).toInt()
}

/** 1분을 채우지 못한 구간은 null — 남길 값이 없다. */
internal fun FocusSegment.secondsOrNull(atElapsed: Long, pausedAtElapsed: Long?): Int? =
    seconds(atElapsed, pausedAtElapsed).takeIf { it >= MIN_SEGMENT_SECONDS }

/** 확정 지점을 그 시각으로 옮긴다 — 다음 구간이 여기서 시작하고 정지 몫은 0에서 다시 쌓인다. */
internal fun FocusSegment.restartedAt(atElapsed: Long, at: Instant): FocusSegment =
    copy(startedAtElapsed = atElapsed, startedAt = at, pausedMillis = 0L)

/**
 * 정지가 이 구간보다 앞에서 시작했으면 구간의 시작부터만 센다 — 그 앞의 정지분은 앞 구간에서 이미
 * 빠졌고, 여기서 한 번 더 빼면 같은 정지가 두 구간을 깎는다.
 */
private fun FocusSegment.pausedSince(pausedAtElapsed: Long, atElapsed: Long): Long =
    (atElapsed - pausedAtElapsed.coerceAtLeast(startedAtElapsed)).coerceAtLeast(0L)
