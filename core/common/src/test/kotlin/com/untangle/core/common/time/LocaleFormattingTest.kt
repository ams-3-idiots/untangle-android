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
    fun `unsupported app language falls back to English and supported regional variants survive`() {
        assertThat(supportedAppLocale(listOf(Locale.FRANCE))).isEqualTo(Locale.ENGLISH)
        assertThat(supportedAppLocale(listOf(Locale.CANADA_FRENCH, Locale.forLanguageTag("es-MX"))))
            .isEqualTo(Locale.forLanguageTag("es-MX"))
    }
}
