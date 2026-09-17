package com.untangle.feature.timer.presentation.component

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FocusLabelTest {

    @Test
    fun `나머지 초는 버린다`() {
        assertThat(focusedMinutesOrNull(3000)).isEqualTo(50)
        assertThat(focusedMinutesOrNull(3059)).isEqualTo(50)
        assertThat(focusedMinutesOrNull(3900)).isEqualTo(65)
    }

    @Test
    fun `1분을 못 채운 누적은 표시할 값이 없다`() {
        assertThat(focusedMinutesOrNull(59)).isNull()
        assertThat(focusedMinutesOrNull(0)).isNull()
        assertThat(focusedMinutesOrNull(-120)).isNull()
    }
}
