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
    fun `준비 상태는 나가기를 묻지 않는다`() {
        assertThat(TimerContract.State().isExitConfirmRequired).isFalse()
    }

    @Test
    fun `진행과 정지는 나가기를 묻는다`() {
        val running = sessionState(pomodoro(endsAtElapsed = 60_000L))
        val paused = sessionState(pomodoro(endsAtElapsed = 60_000L, pausedAtElapsed = 10_000L))

        assertThat(running.isExitConfirmRequired).isTrue()
        assertThat(paused.isExitConfirmRequired).isTrue()
    }

    @Test
    fun `완료는 나가기를 묻지 않는다`() {
        val finished = sessionState(pomodoro(endsAtElapsed = 0L))

        assertThat(finished.isExitConfirmRequired).isFalse()
    }

    /** 휴식은 남길 구간이 없어 나가도 잃는 것이 없다 — 확인 문구도 이 상태에선 참이 아니다. */
    @Test
    fun `휴식은 나가기를 묻지 않는다`() {
        val breakSession = TimerSession(
            mode = TimerMode.BREAK,
            endsAtElapsed = 60_000L,
            plannedMillis = 60_000L,
            segment = null,
        )

        assertThat(sessionState(breakSession).isExitConfirmRequired).isFalse()
    }

    private fun sessionState(session: TimerSession) =
        TimerContract.State(task = Task(id = "t1", title = "보고서 쓰기", subtasks = emptyList()), session = session)

    private fun pomodoro(endsAtElapsed: Long, pausedAtElapsed: Long? = null) = TimerSession(
        mode = TimerMode.POMODORO,
        endsAtElapsed = endsAtElapsed,
        pausedAtElapsed = pausedAtElapsed,
        plannedMillis = 60_000L,
        segment = FocusSegment(
            sessionId = "s",
            rootTaskId = "t1",
            startedAtElapsed = 0L,
            startedAt = Instant.parse("2026-09-17T02:00:00.000Z"),
        ),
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
