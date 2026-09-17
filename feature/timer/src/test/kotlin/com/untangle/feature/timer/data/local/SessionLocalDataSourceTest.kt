package com.untangle.feature.timer.data.local

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.timer.domain.model.FocusSegment
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerSession
import org.junit.Test
import java.time.Instant

class SessionLocalDataSourceTest {

    private val local = SessionLocalDataSource()

    @Test
    fun `새 세션을 시작하면 기존 세션은 남지 않는다`() {
        local.set(session("t1"), nowElapsed = 0L)

        local.set(session("t2"), nowElapsed = 1_000L)

        assertThat(local.session.value).isEqualTo(session("t2"))
    }

    @Test
    fun `세션과 단조 시각을 함께 쓴다`() {
        local.set(session("t1"), nowElapsed = 7_000L)

        assertThat(local.nowElapsed.value).isEqualTo(7_000L)
    }

    @Test
    fun `틱은 시각만 밀고 세션은 그대로 둔다`() {
        local.set(session("t1"), nowElapsed = 0L)

        local.tick(nowElapsed = 3_000L)

        assertThat(local.nowElapsed.value).isEqualTo(3_000L)
        assertThat(local.session.value).isEqualTo(session("t1"))
    }

    private fun session(taskId: String) = TimerSession(
        mode = TimerMode.POMODORO,
        endsAtElapsed = 1_500_000L,
        plannedMillis = 1_500_000L,
        segment = FocusSegment(
            sessionId = "s-$taskId",
            rootTaskId = taskId,
            startedAtElapsed = 0L,
            startedAt = Instant.parse("2026-09-16T09:00:00Z"),
        ),
    )
}
