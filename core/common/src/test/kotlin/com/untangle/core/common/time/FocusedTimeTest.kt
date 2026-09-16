package com.untangle.core.common.time

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FocusedTimeTest {

    @Test
    fun `60분 미만은 분만 남는다`() {
        assertThat(focusedTimeOrNull(3000)).isEqualTo(FocusedTime(hours = 0, minutes = 50))
    }

    @Test
    fun `60분을 넘으면 시간과 분으로 쪼갠다`() {
        assertThat(focusedTimeOrNull(3900)).isEqualTo(FocusedTime(hours = 1, minutes = 5))
        assertThat(focusedTimeOrNull(3600)).isEqualTo(FocusedTime(hours = 1, minutes = 0))
    }

    @Test
    fun `나머지 초는 버린다`() {
        assertThat(focusedTimeOrNull(119)).isEqualTo(FocusedTime(hours = 0, minutes = 1))
    }

    @Test
    fun `1분을 못 채운 누적은 표시할 값이 없다`() {
        assertThat(focusedTimeOrNull(59)).isNull()
        assertThat(focusedTimeOrNull(0)).isNull()
        assertThat(focusedTimeOrNull(-120)).isNull()
    }
}
