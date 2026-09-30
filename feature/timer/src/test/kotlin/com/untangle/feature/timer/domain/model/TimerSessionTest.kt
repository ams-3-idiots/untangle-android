package com.untangle.feature.timer.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

private const val MINUTE = 60_000L

class TimerSessionTest {

    private val startedAt = Instant.parse("2026-09-16T09:00:00Z")

    private val session = TimerSession(
        mode = TimerMode.POMODORO,
        anchorElapsed = 25 * MINUTE,
        plannedMillis = 25 * MINUTE,
        segment = FocusSegment(
            sessionId = "s1",
            rootTaskId = "t1",
            startedAtElapsed = 0L,
            startedAt = startedAt,
        ),
    )

    private val stopwatch = session.copy(
        mode = TimerMode.STOPWATCH,
        anchorElapsed = 0L,
        plannedMillis = null,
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
        assertThat(resumed.anchorElapsed).isEqualTo(32 * MINUTE)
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
    fun `스톱워치의 흐른 시간은 경과한 만큼 늘어난다`() {
        assertThat(stopwatch.elapsedMillis(nowElapsed = 5 * MINUTE)).isEqualTo(5 * MINUTE)
    }

    @Test
    fun `정지를 거친 스톱워치의 흐른 시간은 정지 구간만큼 늘지 않는다`() {
        val resumed = stopwatch.pausedAt(nowElapsed = 5 * MINUTE).resumedAt(nowElapsed = 15 * MINUTE)

        assertThat(resumed.elapsedMillis(nowElapsed = 15 * MINUTE)).isEqualTo(5 * MINUTE)
        assertThat(resumed.elapsedMillis(nowElapsed = 20 * MINUTE)).isEqualTo(10 * MINUTE)
    }

    @Test
    fun `스톱워치 세션은 정지하지 않는 한 언제나 진행 상태다`() {
        assertThat(stopwatch.phase(nowElapsed = 0L)).isEqualTo(TimerPhase.RUNNING)
        assertThat(stopwatch.phase(nowElapsed = 180 * MINUTE)).isEqualTo(TimerPhase.RUNNING)
        assertThat(stopwatch.pausedAt(5 * MINUTE).phase(nowElapsed = 5 * MINUTE))
            .isEqualTo(TimerPhase.PAUSED)
    }

    @Test
    fun `표시할 초는 끝이 정해진 세션에서 올리고 스톱워치에서 내린다`() {
        assertThat(session.displaySeconds(nowElapsed = 25 * MINUTE - 1)).isEqualTo(1L)
        assertThat(stopwatch.displaySeconds(nowElapsed = 1_999L)).isEqualTo(1L)
    }

    @Test
    fun `휴식 세션은 남은 시간과 무관하게 휴식 상태다`() {
        val rest = session.copy(mode = TimerMode.BREAK, segment = null)

        assertThat(rest.phase(nowElapsed = 5 * MINUTE)).isEqualTo(TimerPhase.BREAK)
        assertThat(rest.phase(nowElapsed = 25 * MINUTE)).isEqualTo(TimerPhase.BREAK)
    }

    private fun at(millis: Long): Instant = startedAt.plusMillis(millis)

    @Test
    fun `두 번의 체크와 종료가 세션을 세 구간으로 나누고 합이 정한 시간과 같다`() {
        val first = session.segmentRecord("sub1", atElapsed = 10 * MINUTE, at = at(10 * MINUTE))!!
        val afterFirst = session.segmentConfirmedAt(10 * MINUTE, at(10 * MINUTE))

        val second = afterFirst.segmentRecord("sub2", atElapsed = 22 * MINUTE, at = at(22 * MINUTE))!!
        val afterSecond = afterFirst.segmentConfirmedAt(22 * MINUTE, at(22 * MINUTE))

        val last = afterSecond.segmentRecord(null, atElapsed = 25 * MINUTE, at = at(25 * MINUTE))!!

        assertThat(listOf(first.seconds, second.seconds, last.seconds))
            .containsExactly(600, 720, 180).inOrder()
        assertThat(first.seconds + second.seconds + last.seconds).isEqualTo(25 * 60)
        assertThat(first.startedAt).isEqualTo(startedAt)
        assertThat(first.endedAt).isEqualTo(at(10 * MINUTE))
        assertThat(second.startedAt).isEqualTo(at(10 * MINUTE))
    }

    @Test
    fun `구간 중간의 정지 시간은 그 구간에서 빠진다`() {
        val resumed = session.pausedAt(nowElapsed = 5 * MINUTE).resumedAt(nowElapsed = 10 * MINUTE)

        val record = resumed.segmentRecord(null, atElapsed = 30 * MINUTE, at = at(30 * MINUTE))!!

        assertThat(record.seconds).isEqualTo(25 * 60)
    }

    @Test
    fun `하위 작업이 없는 세션은 할 일 자신에게 귀속된 구간 하나를 만든다`() {
        val record = session.segmentRecord(null, atElapsed = 25 * MINUTE, at = at(25 * MINUTE))!!

        assertThat(record.taskId).isEqualTo("t1")
        assertThat(record.rootTaskId).isEqualTo("t1")
        assertThat(record.seconds).isEqualTo(25 * 60)
        assertThat(record.sessionId).isEqualTo("s1")
    }

    @Test
    fun `구간의 샘플 여부를 기록으로 옮긴다`() {
        val sample = session.copy(segment = session.segment!!.copy(isSample = true))

        assertThat(sample.segmentRecord(null, atElapsed = 25 * MINUTE, at = at(25 * MINUTE))!!.isSample).isTrue()
        assertThat(session.segmentRecord(null, atElapsed = 25 * MINUTE, at = at(25 * MINUTE))!!.isSample).isFalse()
    }

    @Test
    fun `하위 작업에 귀속된 구간은 할 일을 뿌리로 갖는다`() {
        val record = session.segmentRecord("sub1", atElapsed = 10 * MINUTE, at = at(10 * MINUTE))!!

        assertThat(record.taskId).isEqualTo("sub1")
        assertThat(record.rootTaskId).isEqualTo("t1")
    }

    @Test
    fun `1분이 되지 않는 구간은 기록을 만들지 않는다`() {
        assertThat(session.segmentRecord(null, atElapsed = 59_000L, at = at(59_000L))).isNull()
        assertThat(session.segmentRecord(null, atElapsed = MINUTE, at = at(MINUTE))).isNotNull()
    }

    /** 휴식 세션이 그 경우다 — 구간 없이 만들어지므로 저장할 것도 없다. */
    @Test
    fun `구간이 없는 세션은 기록을 만들지 않는다`() {
        val rest = session.copy(mode = TimerMode.BREAK, segment = null)

        assertThat(rest.segmentRecord(null, atElapsed = 5 * MINUTE, at = at(5 * MINUTE))).isNull()
    }

    @Test
    fun `정지 중에 확정한 정지분은 다음 구간에서 다시 빠지지 않는다`() {
        val paused = session.pausedAt(nowElapsed = 5 * MINUTE)
        val first = paused.segmentRecord(null, atElapsed = 8 * MINUTE, at = at(8 * MINUTE))!!
        assertThat(first.seconds).isEqualTo(5 * 60)

        val confirmed = paused.segmentConfirmedAt(8 * MINUTE, at(8 * MINUTE))
        val resumed = confirmed.resumedAt(nowElapsed = 10 * MINUTE)

        val second = resumed.segmentRecord(null, atElapsed = 12 * MINUTE, at = at(12 * MINUTE))!!
        assertThat(second.seconds).isEqualTo(2 * 60)
    }
}
