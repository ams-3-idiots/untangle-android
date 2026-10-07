package com.untangle.feature.chat.presentation.util

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

// `@Config(sdk = [34])`: Robolectric 4.14.1 supports SDK <= 35 while `compileSdk` is 36 —
// booting the default fails.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlannedDateLineTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val today = LocalDate.of(2026, 10, 7)

    private fun line(plannedFor: String?, plannedTime: String? = null, minutes: Int? = null): String? =
        context.plannedDateLine(plannedFor, plannedTime, minutes, today)

    @Test
    fun `date only writes month day and weekday`() {
        assertThat(line("2026-10-09")).isEqualTo("10월 9일 (금)")
    }

    @Test
    fun `date with time writes the twelve hour clock`() {
        assertThat(line("2026-10-07", "15:00")).isEqualTo("10월 7일 (수) 오후 3:00")
    }

    @Test
    fun `noon is afternoon twelve and midnight is morning twelve`() {
        assertThat(line("2026-10-07", "12:00")).isEqualTo("10월 7일 (수) 오후 12:00")
        assertThat(line("2026-10-07", "00:00")).isEqualTo("10월 7일 (수) 오전 12:00")
    }

    @Test
    fun `a date outside the device year carries the year`() {
        assertThat(line("2027-01-04")).isEqualTo("2027년 1월 4일 (월)")
        assertThat(line("2027-01-04", "09:30")).isEqualTo("2027년 1월 4일 (월) 오전 9:30")
    }

    @Test
    fun `range inside one meridiem drops the end meridiem`() {
        assertThat(line("2026-10-10", "14:00", 180)).isEqualTo("10월 10일 (토) 오후 2:00 ~ 5:00")
    }

    @Test
    fun `range across noon keeps both meridiems`() {
        assertThat(line("2026-10-10", "11:00", 120)).isEqualTo("10월 10일 (토) 오전 11:00 ~ 오후 1:00")
    }

    @Test
    fun `range across midnight writes the next day clock as is`() {
        assertThat(line("2026-10-10", "23:00", 120)).isEqualTo("10월 10일 (토) 오후 11:00 ~ 오전 1:00")
    }

    @Test
    fun `duration without a start time adds no end`() {
        assertThat(line("2026-10-10", null, 60)).isEqualTo("10월 10일 (토)")
    }

    @Test
    fun `zero duration adds no end`() {
        assertThat(line("2026-10-10", "14:00", 0)).isEqualTo("10월 10일 (토) 오후 2:00")
    }

    @Test
    fun `time without a date has no line`() {
        assertThat(line(null, "15:00", 60)).isNull()
    }

    @Test
    fun `malformed date has no line`() {
        assertThat(line("2026-10-9", "15:00")).isNull()
    }

    @Test
    fun `device twenty four hour setting is ignored`() {
        ShadowSettings.set24HourTimeFormat(true)

        assertThat(line("2026-10-07", "15:00")).isEqualTo("10월 7일 (수) 오후 3:00")
    }
}
