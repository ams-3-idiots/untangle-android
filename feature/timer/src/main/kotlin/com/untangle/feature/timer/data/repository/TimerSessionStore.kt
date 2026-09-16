package com.untangle.feature.timer.data.repository

import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.database.dao.TimerSessionDao
import com.untangle.core.database.model.TimerSessionEntity
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerSession
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

/**
 * 세션을 디스크에 남기고 되살린다. 저장은 벽시계 축, 복원은 그 벽시계 값을 지금의 단조 축으로
 * 환산한다 — 단조 축 값은 재부팅을 넘기지 못한다.
 */
internal class TimerSessionStore internal constructor(
    private val dao: TimerSessionDao,
    private val clock: Clock,
) {

    /** Hilt는 기본값 파라미터를 채우지 못한다 — 주입 진입점은 시계 없는 이 생성자다. */
    @Inject
    constructor(dao: TimerSessionDao) : this(dao, Clock.systemDefaultZone())

    suspend fun save(session: TimerSession, nowElapsed: Long) {
        // 두 축은 같은 속도로 흐르고 원점만 다르다 — (nowElapsed, nowWall)이 같은 순간을 가리키는
        // 원점 쌍이라 한 축의 차이를 다른 축에 그대로 옮길 수 있다.
        val nowWall = clock.instant()
        fun Long.toWall(): Instant = nowWall.plusMillis(this - nowElapsed)
        dao.upsert(
            TimerSessionEntity(
                sessionId = session.id,
                taskId = session.taskId,
                mode = session.mode.toCode(),
                endsAt = session.endsAtElapsed.toWall().toUtcIsoMillis(),
                pausedAt = session.pausedAtElapsed?.toWall()?.toUtcIsoMillis(),
                startedAt = session.startedAt.toUtcIsoMillis(),
                plannedSeconds = session.plannedMillis?.let { (it / 1000L).toInt() },
            ),
        )
    }

    /** 종료 시각이 이미 지났으면 행을 지우고 null을 준다. */
    suspend fun restore(nowElapsed: Long): TimerSession? {
        val row = dao.get() ?: return null
        val pausedAtWall = row.pausedAt?.let(Instant::parse)
        // 정지 중이던 세션의 남은 시간은 정지 시점에 얼어 있다 — 앱이 꺼져 있던 구간이 세션을 갉아먹지 않는다.
        val remaining =
            Duration.between(pausedAtWall ?: clock.instant(), Instant.parse(row.endsAt)).toMillis()
        if (remaining <= 0L) {
            dao.clear()
            return null
        }
        return TimerSession(
            id = row.sessionId,
            taskId = row.taskId,
            mode = row.mode.toTimerMode(),
            endsAtElapsed = nowElapsed + remaining,
            pausedAtElapsed = if (pausedAtWall != null) nowElapsed else null,
            startedAt = Instant.parse(row.startedAt),
            plannedMillis = row.plannedSeconds?.let { it * 1000L },
        )
    }

    suspend fun clear() = dao.clear()
}

/** `timer_session.mode` 컬럼 계약 — enum 이름을 바꿔도 이 값은 따라가지 않는다. */
private fun TimerMode.toCode(): String = when (this) {
    TimerMode.POMODORO -> "pomodoro"
    TimerMode.BREAK -> "break"
}

private fun String.toTimerMode(): TimerMode = when (this) {
    "break" -> TimerMode.BREAK
    else -> TimerMode.POMODORO
}
