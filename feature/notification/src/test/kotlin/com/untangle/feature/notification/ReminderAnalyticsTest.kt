package com.untangle.feature.notification

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ReminderAnalyticsTest {
    @Test
    fun `예약 식별자는 작업과 예정 시각으로 안정적으로 구분된다`() {
        assertThat(reminderReservationId("task", "2026-09-18T09:00:00Z"))
            .isEqualTo(reminderReservationId("task", "2026-09-18T09:00:00.000Z"))
        assertThat(reminderReservationId("task", "2026-09-18T09:00:00Z"))
            .isNotEqualTo(reminderReservationId("task", "2026-09-18T10:00:00Z"))
    }
}
