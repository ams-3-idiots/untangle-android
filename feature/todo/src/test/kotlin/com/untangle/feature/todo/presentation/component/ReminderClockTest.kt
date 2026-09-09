package com.untangle.feature.todo.presentation.component

import com.google.common.truth.Truth.assertThat
import java.time.LocalTime
import org.junit.Test

/** 문구 조립은 리소스라 단언하지 않는다 — 유닛 테스트에서 `R.string.*`은 전부 0이다. */
class ReminderClockTest {

    @Test
    fun afternoonHour_dropsTwelve() {
        val at = LocalTime.of(13, 0)
        assertThat(isAfternoon(at)).isTrue()
        assertThat(clockHour12(at)).isEqualTo(1)
    }

    @Test
    fun midnight_isTwelveAm() {
        val at = LocalTime.of(0, 30)
        assertThat(isAfternoon(at)).isFalse()
        assertThat(clockHour12(at)).isEqualTo(12)
    }

    @Test
    fun noon_isTwelvePm() {
        val at = LocalTime.of(12, 0)
        assertThat(isAfternoon(at)).isTrue()
        assertThat(clockHour12(at)).isEqualTo(12)
    }
}
