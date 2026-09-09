package com.untangle.feature.todo.presentation.component

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TodayProgressSegmentsTest {

    @Test
    fun segmentFill_fillsFromTheFirstSegment() {
        // 3개 중 1개 완료 — 완료한 할 일의 순번과 무관하게 첫 칸부터 찬다.
        val fills = List(3) { segmentFill(progress = 1f / 3, total = 3, index = it) }

        assertThat(fills[0]).isWithin(TOLERANCE).of(1f)
        assertThat(fills[1]).isWithin(TOLERANCE).of(0f)
        assertThat(fills[2]).isWithin(TOLERANCE).of(0f)
    }

    @Test
    fun segmentFill_midAnimationFillsOneSegmentAtATime() {
        // 애니메이션 중간값 — 앞 칸이 가득 찬 뒤에야 다음 칸이 차오른다.
        val fills = List(3) { segmentFill(progress = 0.5f, total = 3, index = it) }

        assertThat(fills[0]).isWithin(TOLERANCE).of(1f)
        assertThat(fills[1]).isWithin(TOLERANCE).of(0.5f)
        assertThat(fills[2]).isWithin(TOLERANCE).of(0f)
    }

    @Test
    fun segmentFill_allCompletedFillsEverySegment() {
        val fills = List(3) { segmentFill(progress = 1f, total = 3, index = it) }

        fills.forEach { assertThat(it).isWithin(TOLERANCE).of(1f) }
    }

    private companion object {
        const val TOLERANCE = 1e-5f
    }
}
