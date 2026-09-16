package com.untangle.feature.timer.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

private const val MINUTE = 60_000L

class TimerSessionTest {

    private val session = TimerSession(
        id = "s1",
        taskId = "t1",
        mode = TimerMode.POMODORO,
        endsAtElapsed = 25 * MINUTE,
        startedAt = Instant.parse("2026-09-16T09:00:00Z"),
        plannedMillis = 25 * MINUTE,
    )

    @Test
    fun `남은 시간은 경과한 만큼 줄어든다`() {
        assertThat(session.remainingMillis(nowElapsed = 5 * MINUTE)).isEqualTo(20 * MINUTE)
    }

    @Test
    fun `정지 중에는 남은 시간이 멈춰 있다`() {
        val paused = session.pausedAt(nowElapsed = 5 * MINUTE)

        assertThat(paused.isPaused).isTrue()
        assertThat(paused.remainingMillis(nowElapsed = 12 * MINUTE)).isEqualTo(20 * MINUTE)
    }

    @Test
    fun `정지하고 재개하면 종료 시각이 정지 구간만큼 뒤로 밀린다`() {
        val resumed = session.pausedAt(nowElapsed = 5 * MINUTE).resumedAt(nowElapsed = 12 * MINUTE)

        assertThat(resumed.isPaused).isFalse()
        assertThat(resumed.endsAtElapsed).isEqualTo(32 * MINUTE)
        assertThat(resumed.remainingMillis(nowElapsed = 12 * MINUTE)).isEqualTo(20 * MINUTE)
    }

    @Test
    fun `종료 시각을 지나도 남은 시간은 음수가 되지 않는다`() {
        assertThat(session.remainingMillis(nowElapsed = 30 * MINUTE)).isEqualTo(0L)
    }

    @Test
    fun `세션이 없으면 준비 상태다`() {
        val none: TimerSession? = null

        assertThat(none.phase(nowElapsed = 0L)).isEqualTo(TimerPhase.READY)
    }

    @Test
    fun `시간이 남은 세션은 진행 상태다`() {
        assertThat(session.phase(nowElapsed = 5 * MINUTE)).isEqualTo(TimerPhase.RUNNING)
    }

    @Test
    fun `정지한 세션은 정지 상태다`() {
        val paused = session.pausedAt(nowElapsed = 5 * MINUTE)

        assertThat(paused.phase(nowElapsed = 12 * MINUTE)).isEqualTo(TimerPhase.PAUSED)
    }

    @Test
    fun `남은 시간이 0이면 완료 상태다`() {
        assertThat(session.phase(nowElapsed = 25 * MINUTE)).isEqualTo(TimerPhase.FINISHED)
    }

    @Test
    fun `휴식 세션은 남은 시간과 무관하게 휴식 상태다`() {
        val rest = session.copy(mode = TimerMode.BREAK)

        assertThat(rest.phase(nowElapsed = 5 * MINUTE)).isEqualTo(TimerPhase.BREAK)
        assertThat(rest.phase(nowElapsed = 25 * MINUTE)).isEqualTo(TimerPhase.BREAK)
    }
}
