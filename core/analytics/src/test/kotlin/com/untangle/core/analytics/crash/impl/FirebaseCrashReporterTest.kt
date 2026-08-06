package com.untangle.core.analytics.crash.impl

import com.google.common.truth.Truth.assertThat
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.Test

class FirebaseCrashReporterTest {

    private val crashlytics = mockk<FirebaseCrashlytics>(relaxed = true)
    private val reporter = FirebaseCrashReporter(crashlytics)

    @Test
    fun `전송되는 것은 메시지가 걷힌 사본이다`() {
        val sent = slot<Throwable>()
        every { crashlytics.recordException(capture(sent)) } returns Unit

        reporter.recordException(IllegalStateException("""{"assistantText":"병원 예약"}"""))

        assertThat(sent.captured).isInstanceOf(RedactedThrowable::class.java)
        assertThat(sent.captured.message).isEqualTo("java.lang.IllegalStateException")
        assertThat(sent.captured.message).doesNotContain("병원 예약")
    }

    @Test
    fun `브레드크럼 문자열은 손대지 않는다`() {
        val logged = slot<String>()
        every { crashlytics.log(capture(logged)) } returns Unit

        reporter.log("callAi residual failure")

        assertThat(logged.captured).isEqualTo("callAi residual failure")
    }
}
