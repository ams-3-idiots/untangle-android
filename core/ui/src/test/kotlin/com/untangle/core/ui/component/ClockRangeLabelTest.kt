package com.untangle.core.ui.component

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.LocalTime
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric 4.14.1은 SDK 35까지만 지원하고 compileSdk는 37이라 기본값으로는 뜨지 않는다.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko")
class ClockRangeLabelTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `끝이 시작과 같은 오전이면 끝의 오전을 생략한다`() {
        assertThat(context.clockRangeLabel(at(10, 0), at(11, 30))).isEqualTo("오전 10:00 ~ 11:30")
    }

    @Test
    fun `끝이 시작과 같은 오후면 끝의 오후를 생략한다`() {
        assertThat(context.clockRangeLabel(at(13, 5), at(13, 35))).isEqualTo("오후 1:05 ~ 1:35")
        assertThat(context.clockRangeLabel(at(12, 0), at(12, 45))).isEqualTo("오후 12:00 ~ 12:45")
    }

    @Test
    fun `정오를 넘기면 끝에 오후를 적는다`() {
        assertThat(context.clockRangeLabel(at(11, 30), at(12, 30))).isEqualTo("오전 11:30 ~ 오후 12:30")
    }

    @Test
    fun `자정을 넘기면 원래 시작부터 다음 날의 끝까지 적는다`() {
        assertThat(context.clockRangeLabel(at(23, 0), at(1, 0))).isEqualTo("오후 11:00 ~ 오전 1:00")
    }

    @Test
    @Config(qualifiers = "de")
    fun `독일어 오후 범위는 양 끝을 24시간제로 표시한다`() {
        assertThat(context.clockRangeLabel(at(13, 5), at(13, 35))).isEqualTo("13:05 – 13:35")
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun `영어 오후 범위는 양 끝에 올바른 시각을 표시한다`() {
        val range = context.clockRangeLabel(at(13, 5), at(13, 35)).replace('\u202F', ' ').replace('\u00A0', ' ')
        assertThat(range).isEqualTo("1:05 PM – 1:35 PM")
    }

    private fun at(hour: Int, minute: Int): LocalTime = LocalTime.of(hour, minute)
}
