package com.untangle.feature.plan.presentation.util

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BlockDropTest {

    @Test
    fun `끈 거리가 0이어도 시작을 15분 단위로 맞춘다`() {
        assertThat(dropStartMinute(startMinute = 605, draggedDp = 0f)).isEqualTo(600)
    }

    @Test
    fun `한 시간 높이만큼 아래로 끌면 60분 뒤로 옮긴다`() {
        assertThat(dropStartMinute(startMinute = 605, draggedDp = 96f)).isEqualTo(660)
    }

    @Test
    fun `96dp 축에서 15분 칸은 24dp이고 반 칸에서 다음 칸으로 맞춘다`() {
        assertThat(dropStartMinute(startMinute = 600, draggedDp = 11.9f)).isEqualTo(600)
        assertThat(dropStartMinute(startMinute = 600, draggedDp = 12f)).isEqualTo(615)
        assertThat(dropStartMinute(startMinute = 600, draggedDp = 24f)).isEqualTo(615)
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

    private val timeline = Rect(0f, 0f, 400f, 600f)
    private val anytime = Rect(0f, 600f, 400f, 700f)

    private fun target(finger: Offset, acceptsAnytime: Boolean = true, moved: Boolean = true) =
        dropTarget(finger, timeline, anytime, acceptsAnytime, moved) { dropStartMinute(605, 0f) }

    @Test
    fun `타임라인 위에서 slop을 넘기면 15분에 맞춘 분으로 놓는다`() {
        assertThat(target(Offset(100f, 300f))).isEqualTo(DropTarget.Timeline(600))
    }

    @Test
    fun `타임라인 위에서 slop 이하로만 움직였으면 놓지 않는다`() {
        assertThat(target(Offset(100f, 300f), moved = false)).isNull()
    }

    @Test
    fun `블록을 언제든지 줄 위에서 떼면 줄로 보낸다`() {
        assertThat(target(Offset(100f, 650f))).isEqualTo(DropTarget.Anytime)
    }

    @Test
    fun `줄에서 든 카드나 캘린더 일정 블록을 줄 위에서 떼면 놓지 않는다`() {
        assertThat(target(Offset(100f, 650f), acceptsAnytime = false)).isNull()
    }

    @Test
    fun `두 영역 밖에서 떼면 놓지 않는다`() {
        assertThat(target(Offset(100f, 800f))).isNull()
    }

    @Test
    fun `startMinuteAt은 blockTopDp의 역함수다`() {
        assertThat(startMinuteAt(blockTopDp(600))).isEqualTo(600)
    }

    @Test
    fun `카드를 오후 2시 53분까지 끌면 오후 3시에 맞춘다`() {
        val liftedStart = startMinuteAt(blockTopDp(840))

        assertThat(dropStartMinute(liftedStart, minutesToDp(53))).isEqualTo(900)
    }
}
