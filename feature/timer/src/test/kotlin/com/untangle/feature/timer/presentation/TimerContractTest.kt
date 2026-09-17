package com.untangle.feature.timer.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.timer.domain.model.FocusSegment
import com.untangle.feature.timer.domain.model.Subtask
import com.untangle.feature.timer.domain.model.Task
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerSession
import org.junit.Test
import java.time.Instant

class TimerContractTest {

    @Test
    fun `미완료가 완료보다 먼저 온다`() {
        val state = state(
            subtask("s1", completedAt = "2026-09-16T12:48:00.000Z"),
            subtask("s2"),
        )

        assertThat(state.orderedSubtasks.map { it.id }).containsExactly("s2", "s1").inOrder()
    }

    @Test
    fun `완료끼리는 나중에 완료한 것이 위에 온다`() {
        val state = state(
            subtask("s1", completedAt = "2026-09-16T12:48:00.000Z"),
            subtask("s2", completedAt = "2026-09-16T13:00:00.000Z"),
            subtask("s3", completedAt = "2026-09-16T12:38:00.000Z"),
        )

        assertThat(state.orderedSubtasks.map { it.id }).containsExactly("s2", "s1", "s3").inOrder()
    }

    @Test
    fun `완료 시각이 없는 행은 완료 묶음의 맨 아래다`() {
        val state = state(
            subtask("s0", completedAt = null, isDone = true),
            subtask("s1", completedAt = "2026-09-16T12:48:00.000Z"),
            subtask("s2"),
        )

        assertThat(state.orderedSubtasks.map { it.id }).containsExactly("s2", "s1", "s0").inOrder()
    }

    @Test
    fun `스톱워치 링은 한 시간에 한 바퀴를 채우고 다시 0에서 시작한다`() {
        val almostFull = stopwatchState(elapsed = 59 * MILLIS_PER_MINUTE)
        val wrapped = stopwatchState(elapsed = 60 * MILLIS_PER_MINUTE)

        assertThat(almostFull.elapsedFraction).isWithin(0.001f).of(59f / 60f)
        assertThat(wrapped.elapsedFraction).isEqualTo(0f)
    }

    @Test
    fun `스톱워치 준비 상태의 표시 초는 0이다`() {
        val stopwatch = TimerContract.State(mode = TimerMode.STOPWATCH, durationMinutes = 25)
        val pomodoro = TimerContract.State(mode = TimerMode.POMODORO, durationMinutes = 25)

        assertThat(stopwatch.displaySeconds).isEqualTo(0L)
        assertThat(pomodoro.displaySeconds).isEqualTo(25 * SECONDS_PER_MINUTE)
    }

    @Test
    fun `스톱워치에서는 휠이 열리지 않고 끝나는 시각 줄도 없다`() {
        val ready = TimerContract.State(mode = TimerMode.STOPWATCH)

        assertThat(ready.isDurationEditable).isFalse()
        assertThat(TimerContract.State(mode = TimerMode.POMODORO).isDurationEditable).isTrue()
        assertThat(stopwatchState(elapsed = 10 * MILLIS_PER_MINUTE).isEndsAtLabelVisible).isFalse()
    }

    @Test
    fun `준비 상태는 나가기를 묻지 않는다`() {
        assertThat(TimerContract.State().isExitConfirmRequired).isFalse()
    }

    @Test
    fun `진행과 정지는 나가기를 묻는다`() {
        val running = sessionState(pomodoro(anchorElapsed = 60_000L))
        val paused = sessionState(pomodoro(anchorElapsed = 60_000L, pausedAtElapsed = 10_000L))

        assertThat(running.isExitConfirmRequired).isTrue()
        assertThat(paused.isExitConfirmRequired).isTrue()
    }

    /** 스톱워치에는 완료가 없어 이 둘이 끝까지 묻는 쪽에 남는다. */
    @Test
    fun `스톱워치의 진행과 정지도 나가기를 묻는다`() {
        val running = stopwatchState(elapsed = 10 * MILLIS_PER_MINUTE)

        assertThat(running.isExitConfirmRequired).isTrue()
    }

    @Test
    fun `완료는 나가기를 묻지 않는다`() {
        val finished = sessionState(pomodoro(anchorElapsed = 0L))

        assertThat(finished.isExitConfirmRequired).isFalse()
    }

    /** 휴식은 남길 구간이 없어 나가도 잃는 것이 없다 — 확인 문구도 이 상태에선 참이 아니다. */
    @Test
    fun `휴식은 나가기를 묻지 않는다`() {
        val breakSession = TimerSession(
            mode = TimerMode.BREAK,
            anchorElapsed = 60_000L,
            plannedMillis = 60_000L,
            segment = null,
        )

        assertThat(sessionState(breakSession).isExitConfirmRequired).isFalse()
    }

    private fun sessionState(session: TimerSession) =
        TimerContract.State(task = Task(id = "t1", title = "보고서 쓰기", subtasks = emptyList()), session = session)

    private fun pomodoro(anchorElapsed: Long, pausedAtElapsed: Long? = null) = TimerSession(
        mode = TimerMode.POMODORO,
        anchorElapsed = anchorElapsed,
        pausedAtElapsed = pausedAtElapsed,
        plannedMillis = 60_000L,
        segment = segment(),
    )

    private fun stopwatchState(elapsed: Long) = TimerContract.State(
        mode = TimerMode.STOPWATCH,
        session = TimerSession(
            mode = TimerMode.STOPWATCH,
            anchorElapsed = 0L,
            plannedMillis = null,
            segment = segment(),
        ),
        nowElapsed = elapsed,
    )

    private fun segment() = FocusSegment(
        sessionId = "session",
        rootTaskId = "t1",
        startedAtElapsed = 0L,
        startedAt = Instant.EPOCH,
    )

    private fun state(vararg subtasks: Subtask) =
        TimerContract.State(task = Task(id = "t1", title = "보고서 쓰기", subtasks = subtasks.toList()))

    private fun subtask(
        id: String,
        completedAt: String? = null,
        isDone: Boolean = completedAt != null,
    ) = Subtask(
        id = id,
        title = id,
        isDone = isDone,
        completedAt = completedAt?.let(Instant::parse),
    )
}
