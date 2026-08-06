package com.untangle.core.common.time

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TimestampsTest {

    @Test
    fun output_isExactly24Chars() {
        assertThat(utcNowIsoMillis()).hasLength(24)
    }

    @Test
    fun output_matchesIsoMillisUtcRegex() {
        val regex = Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$""")
        assertThat(regex.matches(utcNowIsoMillis())).isTrue()
    }

    @Test
    fun output_alwaysEndsWithZ() {
        assertThat(utcNowIsoMillis()).endsWith("Z")
    }

    @Test
    fun output_hasThreeDigitMillis() {
        val stamp = utcNowIsoMillis()
        assertThat(stamp[19]).isEqualTo('.')
        val millis = stamp.substring(20, 23)
        assertThat(millis).hasLength(3)
        assertThat(millis.all { it.isDigit() }).isTrue()
    }

    @Test
    fun lexicographicOrderMatchesChronological() {
        val first = utcNowIsoMillis()
        val second = utcNowIsoMillis()
        assertThat(first <= second).isTrue()
    }
}
