package com.untangle.feature.plan.presentation.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TimelineGeometryTest {

    @Test
    fun `상단 패딩을 제외한 뷰포트 앞뒤에 한 시간씩 여유를 둔다`() {
        assertThat(visibleHourMarks(scrollDp = 976f, viewportDp = 384f, paddingDp = 16f))
            .isEqualTo(9..15)
        assertThat(visibleHourMarks(scrollDp = 977f, viewportDp = 384f, paddingDp = 16f))
            .isEqualTo(9..16)
    }

    @Test
    fun `첫 시간과 마지막 시간과 하루보다 큰 뷰포트의 범위를 제한한다`() {
        assertThat(visibleHourMarks(scrollDp = 0f, viewportDp = 384f, paddingDp = 16f))
            .isEqualTo(0..5)
        assertThat(visibleHourMarks(scrollDp = 1900f, viewportDp = 500f, paddingDp = 16f))
            .isEqualTo(18..24)
        assertThat(visibleHourMarks(scrollDp = 0f, viewportDp = 3000f, paddingDp = 16f))
            .isEqualTo(0..24)
    }

    @Test
    fun `경계에 걸친 글자를 포함한 눈금은 모든 스크롤 위치에서 그리기 범위에 남는다`() {
        for (scroll in 0..1900) {
            val range = visibleHourMarks(scroll.toFloat(), viewportDp = 500f, paddingDp = 16f)
            for (hour in 0..24) {
                val y = 16f + hour * HOUR_HEIGHT_DP
                if (y >= scroll - 14f && y <= scroll + 514f) {
                    assertThat(hour in range).isTrue()
                }
            }
        }
    }

    @Test
    fun `한 시간은 96dp이고 하루는 2304dp다`() {
        assertThat(minutesToDp(60)).isEqualTo(96f)
        assertThat(minutesToDp(15)).isEqualTo(24f)
        assertThat(minutesToDp(1440)).isEqualTo(2304f)
        assertThat(dpToMinutes(48f)).isEqualTo(30f)
        assertThat(dpToMinutes(96f)).isEqualTo(60f)
    }

    @Test
    fun `모든 정수 분은 dp를 거쳐 같은 분으로 복원된다`() {
        for (minute in 0..1440) {
            assertThat(dpToMinutes(minutesToDp(minute))).isWithin(0.001f).of(minute.toFloat())
            assertThat(startMinuteAt(blockTopDp(minute))).isEqualTo(minute)
        }
    }

    @Test
    fun `연속한 블록은 격자선 안쪽 1dp와 사이 2dp를 유지한다`() {
        val start = 600
        val length = 15

        assertThat(blockTopDp(start)).isEqualTo(961f)
        assertThat(blockHeightDp(length)).isEqualTo(22f)
        assertThat(blockTopDp(start + length) - blockTopDp(start) - blockHeightDp(length)).isEqualTo(2f)
        assertThat(blockHeightDp(0)).isEqualTo(0f)
    }

    @Test
    fun `메타 최소 높이 50dp는 인셋을 뺀 블록 높이로 판단한다`() {
        assertThat(showsSubtaskMeta(blockHeightDp(26))).isFalse()
        assertThat(showsSubtaskMeta(blockHeightDp(15))).isFalse()
        assertThat(showsSubtaskMeta(blockHeightDp(32))).isFalse()
        assertThat(showsSubtaskMeta(blockHeightDp(33))).isTrue()
        assertThat(showsSubtaskMeta(49f)).isFalse()
        assertThat(showsSubtaskMeta(50f)).isTrue()
    }
}
