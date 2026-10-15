package com.untangle.feature.todo

import com.untangle.core.analytics.event.api.AnalyticsHelper
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import java.time.Instant

class ReminderAnalyticsTest {
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val at = Instant.parse("2026-09-18T09:00:00Z")

    @Test
    fun `변경 없는 저장은 새 설정으로 세지 않는다`() {
        analytics.logReminderChanged("task", false, at, at)
        analytics.logReminderChanged("task", false, null, null)
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `예약 수정은 이전과 새 예약을 연결한다`() {
        val later = at.plusSeconds(3600)
        analytics.logReminderChanged("task", false, at, later)
        verify(exactly = 1) { analytics.logEvent("reminder_updated", match {
            it["previous_reservation_id"] == "task:${at.toEpochMilli()}" &&
                it["reservation_id"] == "task:${later.toEpochMilli()}"
        }) }
    }

    @Test
    fun `설정과 해제는 별개의 사건이다`() {
        analytics.logReminderChanged("task", true, null, at)
        analytics.logReminderChanged("task", false, at, null)
        verify(exactly = 1) {
            analytics.logEvent(
                "reminder_set",
                match { it["reservation_id"] == "task:${at.toEpochMilli()}" && it["is_sample"] == true },
            )
        }
        verify(exactly = 1) { analytics.logEvent("reminder_cancelled", match { it["previous_reservation_id"] == "task:${at.toEpochMilli()}" }) }
    }
}
