package com.untangle.feature.plan.presentation.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TimelineGeometryTest {

    @Test
    fun `한 시간은 104dp이고 하루는 2496dp다`() {
        assertThat(minutesToDp(60)).isEqualTo(104f)
        assertThat(minutesToDp(1440)).isEqualTo(2496f)
        assertThat(dpToMinutes(52f)).isEqualTo(30f)
        assertThat(dpToMinutes(104f)).isEqualTo(60f)
    }

    @Test
    fun `모든 정수 분은 dp를 거쳐 같은 분으로 복원된다`() {
        for (minute in 0..1440) {
            assertThat(dpToMinutes(minutesToDp(minute))).isWithin(0.001f).of(minute.toFloat())
            assertThat(startMinuteAt(blockTopDp(minute))).isEqualTo(minute)
        }
    }

    @Test
    fun `연속한 블록은 격자선 안쪽 2dp와 사이 4dp를 유지한다`() {
        val start = 600
        val length = 15

        assertThat(blockTopDp(start)).isEqualTo(1042f)
        assertThat(blockHeightDp(length)).isEqualTo(22f)
        assertThat(blockTopDp(start + length) - blockTopDp(start) - blockHeightDp(length)).isEqualTo(4f)
        assertThat(blockHeightDp(0)).isEqualTo(0f)
    }

    @Test
    fun `메타 최소 높이 50dp는 인셋을 뺀 블록 높이로 판단한다`() {
        assertThat(showsSubtaskMeta(blockHeightDp(26))).isFalse()
        assertThat(showsSubtaskMeta(blockHeightDp(28))).isFalse()
        assertThat(showsSubtaskMeta(blockHeightDp(30))).isFalse()
        assertThat(showsSubtaskMeta(blockHeightDp(31))).isFalse()
        assertThat(showsSubtaskMeta(blockHeightDp(32))).isTrue()
        assertThat(showsSubtaskMeta(49f)).isFalse()
        assertThat(showsSubtaskMeta(50f)).isTrue()
    }
}
