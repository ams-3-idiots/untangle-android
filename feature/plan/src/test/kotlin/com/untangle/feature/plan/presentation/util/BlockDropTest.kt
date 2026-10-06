package com.untangle.feature.plan.presentation.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BlockDropTest {

    @Test
    fun `끈 거리가 0이어도 시작을 15분 단위로 맞춘다`() {
        assertThat(dropStartMinute(startMinute = 605, lengthMinutes = 50, draggedDp = 0f)).isEqualTo(600)
    }

    @Test
    fun `한 시간 높이만큼 아래로 끌면 60분 뒤로 옮기고 끝은 시작에 길이를 더한 값이다`() {
        val start = dropStartMinute(startMinute = 605, lengthMinutes = 50, draggedDp = HOUR_HEIGHT_DP)

        assertThat(start).isEqualTo(660)
        assertThat(start + 50).isEqualTo(710)
    }

    @Test
    fun `크게 위로 끌면 0시에서 멈춘다`() {
        assertThat(dropStartMinute(startMinute = 605, lengthMinutes = 50, draggedDp = -5_000f)).isEqualTo(0)
    }

    @Test
    fun `크게 아래로 끌면 끝이 24시가 되는 시작에서 멈추고 그 시작은 15의 배수가 아닐 수 있다`() {
        val start = dropStartMinute(startMinute = 605, lengthMinutes = 50, draggedDp = 5_000f)

        assertThat(start).isEqualTo(1390)
        assertThat(start + 50).isEqualTo(MINUTES_PER_DAY)
    }

    @Test
    fun `23시 30분 시작 60분 블록은 끈 거리가 0이어도 끝이 24시를 넘지 않게 23시로 당겨진다`() {
        assertThat(dropStartMinute(startMinute = 1410, lengthMinutes = 60, draggedDp = 0f)).isEqualTo(1380)
    }

    @Test
    fun `길이가 하루 이상이어도 예외 없이 0시에 둔다`() {
        assertThat(dropStartMinute(startMinute = 300, lengthMinutes = MINUTES_PER_DAY, draggedDp = 200f)).isEqualTo(0)
        assertThat(dropStartMinute(startMinute = 300, lengthMinutes = MINUTES_PER_DAY + 120, draggedDp = -200f)).isEqualTo(0)
    }
}
