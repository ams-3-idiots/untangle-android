package com.untangle.feature.plan.presentation.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BlockResizeTest {

    private val halfHour = 56f

    @Test
    fun `112dp 아래로 끌면 시작을 유지하고 길이가 한 시간 늘어난다`() {
        val resized = resizeBlock(ResizeEdge.Bottom, startMinute = 600, blockMinutes = 60, draggedDp = 112f)

        assertThat(resized).isEqualTo(ResizedBlock(startMinute = 600, endMinute = 720))
    }

    @Test
    fun `112dp 위로 끌면 끝을 유지하고 시작이 한 시간 앞당겨진다`() {
        val resized = resizeBlock(ResizeEdge.Top, startMinute = 600, blockMinutes = 60, draggedDp = -112f)

        assertThat(resized).isEqualTo(ResizedBlock(startMinute = 540, endMinute = 660))
    }

    @Test
    fun `아래쪽 점을 30분 끌면 끝만 15분 단위로 맞추고 시작은 그대로 둔다`() {
        val resized = resizeBlock(ResizeEdge.Bottom, startMinute = 605, blockMinutes = 60, draggedDp = halfHour)

        assertThat(resized).isEqualTo(ResizedBlock(startMinute = 605, endMinute = 690))
    }

    @Test
    fun `위쪽 점을 30분 당기면 시작만 15분 단위로 맞추고 끝은 그대로 둔다`() {
        val resized = resizeBlock(ResizeEdge.Top, startMinute = 605, blockMinutes = 60, draggedDp = -halfHour)

        assertThat(resized).isEqualTo(ResizedBlock(startMinute = 570, endMinute = 665))
    }

    @Test
    fun `소요시간 없는 60분 블록의 아래쪽 점을 30분 끌면 90분이 된다`() {
        val resized = resizeBlock(ResizeEdge.Bottom, startMinute = 600, blockMinutes = 60, draggedDp = halfHour)

        assertThat(resized.minutes).isEqualTo(90)
    }

    @Test
    fun `아래쪽 점을 크게 위로 끌면 길이 15분에서 멈춘다`() {
        val resized = resizeBlock(ResizeEdge.Bottom, startMinute = 600, blockMinutes = 60, draggedDp = -5_000f)

        assertThat(resized).isEqualTo(ResizedBlock(startMinute = 600, endMinute = 615))
    }

    @Test
    fun `위쪽 점을 크게 아래로 끌면 길이 15분에서 멈춘다`() {
        val resized = resizeBlock(ResizeEdge.Top, startMinute = 600, blockMinutes = 60, draggedDp = 5_000f)

        assertThat(resized).isEqualTo(ResizedBlock(startMinute = 645, endMinute = 660))
    }

    @Test
    fun `위쪽 점은 0시에서 멈춘다`() {
        val resized = resizeBlock(ResizeEdge.Top, startMinute = 600, blockMinutes = 60, draggedDp = -5_000f)

        assertThat(resized.startMinute).isEqualTo(0)
    }

    @Test
    fun `아래쪽 점은 24시에서 멈춘다`() {
        val resized = resizeBlock(ResizeEdge.Bottom, startMinute = 600, blockMinutes = 60, draggedDp = 5_000f)

        assertThat(resized.endMinute).isEqualTo(MINUTES_PER_DAY)
    }

    @Test
    fun `자정을 넘는 블록은 아래쪽 점이 없고 위쪽 점만 하루 안에서 움직인다`() {
        assertThat(hasBottomHandle(startMinute = 1380, blockMinutes = 120)).isFalse()

        val down = resizeBlock(ResizeEdge.Top, startMinute = 1380, blockMinutes = 120, draggedDp = 5_000f)
        val up = resizeBlock(ResizeEdge.Top, startMinute = 1380, blockMinutes = 120, draggedDp = -5_000f)

        assertThat(down).isEqualTo(ResizedBlock(startMinute = 1425, endMinute = 1500))
        assertThat(up).isEqualTo(ResizedBlock(startMinute = 0, endMinute = 1500))
    }

    @Test
    fun `정확히 24시에 끝나는 블록까지만 아래쪽 점이 있다`() {
        assertThat(hasBottomHandle(startMinute = 1380, blockMinutes = 60)).isTrue()
        assertThat(hasBottomHandle(startMinute = 1380, blockMinutes = 61)).isFalse()
    }

    @Test
    fun `15분보다 짧은 블록도 축 경계 안의 값을 낸다`() {
        val top = resizeBlock(ResizeEdge.Top, startMinute = 0, blockMinutes = 10, draggedDp = 0f)
        val bottom = resizeBlock(ResizeEdge.Bottom, startMinute = 1435, blockMinutes = 5, draggedDp = 0f)

        assertThat(top).isEqualTo(ResizedBlock(startMinute = 0, endMinute = 10))
        assertThat(bottom).isEqualTo(ResizedBlock(startMinute = 1435, endMinute = 1440))
    }
}
