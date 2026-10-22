package com.untangle.core.common.time

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.util.Locale
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalizedDisplayTest {
    @Test
    fun `month heading uses local month name and local field order`() {
        val date = LocalDate.of(2026, 10, 22)
        for ((locale, heading) in listOf(
            Locale.ENGLISH to "October 2026",
            Locale.KOREA to "2026년 10월",
            Locale.JAPAN to "2026年10月",
            Locale.GERMANY to "Oktober 2026",
            Locale.forLanguageTag("es") to "octubre de 2026",
        )) {
            assertThat(formatDate(date, "yMMMM", locale)).isEqualTo(heading)
        }
    }

    @Test
    fun `duration uses local units and handles zero and the hour boundary`() {
        assertThat(formatDuration(0, Locale.ENGLISH)).isEqualTo("0 min")
        assertThat(formatDuration(59, Locale.ENGLISH)).isEqualTo("59 min")
        for ((locale, hour) in listOf(
            Locale.ENGLISH to "1 hr",
            Locale.KOREA to "1시간",
            Locale.JAPAN to "1 時間",
            Locale.GERMANY to "1 Std.",
            Locale.forLanguageTag("es") to "1 h",
        )) {
            assertThat(formatDuration(60, locale)).isEqualTo(hour)
        }
        assertThat(formatDuration(90, Locale.GERMANY)).isEqualTo("1 Std., 30 Min.")
    }

    @Test
    fun `hour grid label has no minutes and follows the local hour cycle`() {
        for ((locale, label) in listOf(
            Locale.ENGLISH to "2\u202FPM",
            Locale.KOREA to "오후 2시",
            Locale.JAPAN to "14時",
            Locale.GERMANY to "14 Uhr",
            Locale.forLanguageTag("es") to "14",
        )) {
            assertThat(formatHour(14, locale)).isEqualTo(label)
        }
        assertThat(formatHour(0, Locale.KOREA)).isEqualTo("오전 12시")
    }
}
