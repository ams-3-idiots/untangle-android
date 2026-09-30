package com.untangle.feature.timer

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.timer.domain.model.FocusSegment
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerSession
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import java.time.Instant

class TimerAnalyticsTest {
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val session = TimerSession(
        mode = TimerMode.POMODORO,
        anchorElapsed = 1_500_000,
        plannedMillis = 1_500_000,
        segment = FocusSegment("session", "task", 0, Instant.EPOCH),
    )

    @Test
    fun `휴식은 집중 시작과 종료에 포함하지 않는다`() {
        val rest = session.copy(mode = TimerMode.BREAK, segment = null)
        analytics.logFocusStarted(rest, 30)
        analytics.logFocusEnded(rest, "elapsed")
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `작업 예상과 타이머 목표를 서로 다른 값으로 보낸다`() {
        analytics.logFocusStarted(session, 60)
        verify(exactly = 1) { analytics.logEvent("focus_session_started", match {
            it["estimated_minutes"] == 60 && it["planned_seconds"] == 1500L &&
                it["task_id"] == "task" && it["session_id"] == "session" && it["is_sample"] == false
        }) }
    }

    @Test
    fun `샘플 구간은 시작과 종료 이벤트에 is_sample true를 싣는다`() {
        val sample = session.copy(segment = session.segment!!.copy(isSample = true))
        analytics.logFocusStarted(sample, null)
        analytics.logFocusEnded(sample, "elapsed")
        verify(exactly = 1) { analytics.logEvent("focus_session_started", match { it["is_sample"] == true }) }
        verify(exactly = 1) { analytics.logEvent("focus_session_ended", match { it["is_sample"] == true }) }
    }

    @Test
    fun `스톱워치의 목표와 미입력 예상은 0으로 만들지 않는다`() {
        analytics.logFocusStarted(session.copy(mode = TimerMode.STOPWATCH, plannedMillis = null), null)
        verify { analytics.logEvent("focus_session_started", match {
            it["mode"] == "stopwatch" && it["planned_seconds"] == null && it["estimated_minutes"] == null
        }) }
    }
}
