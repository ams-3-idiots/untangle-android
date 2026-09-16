package com.untangle.feature.timer.data

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerSession
import org.junit.Test
import java.time.Instant

class TimerSessionHolderTest {

    private val holder = TimerSessionHolder()

    @Test
    fun `새 세션을 시작하면 기존 세션은 남지 않는다`() {
        holder.set(session("t1"))

        holder.set(session("t2"))

        assertThat(holder.session.value).isEqualTo(session("t2"))
    }

    @Test
    fun `세션이 없으면 갱신은 아무것도 만들지 않는다`() {
        holder.update { it.copy(pausedAtElapsed = 0L) }

        assertThat(holder.session.value).isNull()
    }

    private fun session(taskId: String) = TimerSession(
        taskId = taskId,
        mode = TimerMode.POMODORO,
        endsAtElapsed = 1_500_000L,
        startedAt = Instant.parse("2026-09-16T09:00:00Z"),
    )
}
