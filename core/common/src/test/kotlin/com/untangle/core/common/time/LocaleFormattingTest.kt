package com.untangle.core.common.time

import com.google.common.truth.Truth.assertThat
import java.time.LocalTime
import java.util.Locale
import org.junit.Test

class LocaleFormattingTest {
    @Test
    fun `display time follows locale and leaves the wall clock value intact`() {
        val time = LocalTime.of(14, 5)
        assertThat(formatClock(time, Locale.GERMANY)).isEqualTo("14:05")
        assertThat(formatClock(time, Locale.KOREA)).isEqualTo("오후 2:05")
        assertThat(time.toPlannedTimeKey()).isEqualTo("14:05")
    }

    @Test
    fun `wheel fields come from the same pattern as the clock label`() {
        for ((locale, fields) in listOf(
            Locale.KOREA to ClockFields(is24Hour = false, meridiemFirst = true, padsHour = false),
            Locale.US to ClockFields(is24Hour = false, meridiemFirst = false, padsHour = false),
            Locale.JAPAN to ClockFields(is24Hour = true, meridiemFirst = false, padsHour = false),
            Locale.GERMANY to ClockFields(is24Hour = true, meridiemFirst = false, padsHour = true),
            Locale.forLanguageTag("es") to ClockFields(is24Hour = true, meridiemFirst = false, padsHour = false),
        )) {
            assertThat(clockFields(locale)).isEqualTo(fields)
        }
    }

    @Test
    fun `unsupported app language falls back to English and supported regional variants survive`() {
        assertThat(supportedAppLocale(listOf(Locale.FRANCE))).isEqualTo(Locale.ENGLISH)
        assertThat(supportedAppLocale(listOf(Locale.CANADA_FRENCH, Locale.forLanguageTag("es-MX"))))
            .isEqualTo(Locale.forLanguageTag("es-MX"))
    }
}
