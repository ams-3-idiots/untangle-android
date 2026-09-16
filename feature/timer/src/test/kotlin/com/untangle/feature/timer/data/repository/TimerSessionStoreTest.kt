package com.untangle.feature.timer.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TimerSessionDao
import com.untangle.core.database.model.TimerSessionEntity
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerSession
import com.untangle.feature.timer.domain.model.isPaused
import com.untangle.feature.timer.domain.model.remainingMillis
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

private const val MINUTE = 60_000L
private val START: Instant = Instant.parse("2026-09-16T09:00:00Z")

private class FakeTimerSessionDao : TimerSessionDao {
    var row: TimerSessionEntity? = null

    override suspend fun get(): TimerSessionEntity? = row

    override suspend fun upsert(session: TimerSessionEntity) {
        row = session
    }

    override suspend fun clear() {
        row = null
    }
}

class TimerSessionStoreTest {

    private val dao = FakeTimerSessionDao()

    @Test
    fun `프로세스가 다시 떠 단조 축 기준점이 달라져도 종료 시각이 보존된다`() = runTest {
        store(at = START).save(session(endsAtElapsed = 10_000L + 25 * MINUTE), nowElapsed = 10_000L)

        val restored = store(at = START.plusMillis(5 * MINUTE)).restore(nowElapsed = 900_000L)!!

        assertThat(restored.remainingMillis(nowElapsed = 900_000L)).isEqualTo(20 * MINUTE)
        assertThat(restored.endsAtElapsed).isEqualTo(900_000L + 20 * MINUTE)
        assertThat(restored.taskId).isEqualTo("t1")
        assertThat(restored.mode).isEqualTo(TimerMode.POMODORO)
        assertThat(restored.startedAt).isEqualTo(START)
    }

    @Test
    fun `복원한 세션의 id는 저장한 값 그대로다`() = runTest {
        store(at = START).save(session(endsAtElapsed = 25 * MINUTE), nowElapsed = 0L)

        val restored = store(at = START.plusMillis(MINUTE)).restore(nowElapsed = 900_000L)!!

        assertThat(restored.id).isEqualTo("s1")
    }

    @Test
    fun `정한 시간은 초로 저장되어 밀리초로 돌아온다`() = runTest {
        store(at = START).save(session(endsAtElapsed = 25 * MINUTE), nowElapsed = 0L)

        assertThat(dao.row!!.plannedSeconds).isEqualTo(1_500)
        assertThat(store(at = START).restore(nowElapsed = 0L)!!.plannedMillis).isEqualTo(25 * MINUTE)
    }

    @Test
    fun `시간 제한이 없는 세션은 정한 시간이 null로 남는다`() = runTest {
        store(at = START).save(
            session(endsAtElapsed = 25 * MINUTE, plannedMillis = null),
            nowElapsed = 0L,
        )

        assertThat(dao.row!!.plannedSeconds).isNull()
        assertThat(store(at = START).restore(nowElapsed = 0L)!!.plannedMillis).isNull()
    }

    @Test
    fun `정지한 채 저장한 세션은 꺼져 있던 시간만큼 줄지 않는다`() = runTest {
        val paused = session(endsAtElapsed = 25 * MINUTE, pausedAtElapsed = 5 * MINUTE)
        store(at = START).save(paused, nowElapsed = 5 * MINUTE)

        val restored = store(at = START.plusMillis(60 * MINUTE)).restore(nowElapsed = 0L)!!

        assertThat(restored.isPaused).isTrue()
        assertThat(restored.remainingMillis(nowElapsed = 0L)).isEqualTo(20 * MINUTE)
    }

    @Test
    fun `복원 시 종료 시각이 이미 지났으면 행을 지우고 null을 준다`() = runTest {
        store(at = START).save(session(endsAtElapsed = 25 * MINUTE), nowElapsed = 0L)

        val restored = store(at = START.plusMillis(30 * MINUTE)).restore(nowElapsed = 0L)

        assertThat(restored).isNull()
        assertThat(dao.row).isNull()
    }

    @Test
    fun `저장된 세션이 없으면 복원은 null이다`() = runTest {
        assertThat(store(at = START).restore(nowElapsed = 0L)).isNull()
    }

    @Test
    fun `지우면 행이 남지 않는다`() = runTest {
        val store = store(at = START)
        store.save(session(endsAtElapsed = 25 * MINUTE), nowElapsed = 0L)

        store.clear()

        assertThat(dao.row).isNull()
    }

    private fun store(at: Instant) = TimerSessionStore(dao, Clock.fixed(at, ZoneOffset.UTC))

    private fun session(
        endsAtElapsed: Long,
        pausedAtElapsed: Long? = null,
        plannedMillis: Long? = 25 * MINUTE,
    ) = TimerSession(
        id = "s1",
        taskId = "t1",
        mode = TimerMode.POMODORO,
        endsAtElapsed = endsAtElapsed,
        pausedAtElapsed = pausedAtElapsed,
        startedAt = START,
        plannedMillis = plannedMillis,
    )
}
