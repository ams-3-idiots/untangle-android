package com.untangle.feature.plan.presentation.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BlockDropTest {

    @Test
    fun `끈 거리가 0이어도 시작을 15분 단위로 맞춘다`() {
        assertThat(dropStartMinute(startMinute = 605, draggedDp = 0f)).isEqualTo(600)
    }

    @Test
    fun `한 시간 높이만큼 아래로 끌면 60분 뒤로 옮긴다`() {
        assertThat(dropStartMinute(startMinute = 605, draggedDp = HOUR_HEIGHT_DP)).isEqualTo(660)
    }

    @Test
    fun `크게 위로 끌면 0시에서 멈춘다`() {
        assertThat(dropStartMinute(startMinute = 605, draggedDp = -5_000f)).isEqualTo(0)
    }

    @Test
    fun `크게 아래로 끌면 하루의 마지막 15분 칸인 23시 45분에서 멈춘다`() {
        assertThat(dropStartMinute(startMinute = 605, draggedDp = 5_000f)).isEqualTo(MINUTES_PER_DAY - 15)
    }

    @Test
    fun `23시 30분처럼 자정에 가까운 시작도 앞으로 당기지 않는다`() {
        assertThat(dropStartMinute(startMinute = 1380, draggedDp = HOUR_HEIGHT_DP / 2)).isEqualTo(1410)
    }
}
