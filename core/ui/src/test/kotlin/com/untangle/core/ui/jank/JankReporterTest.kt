package com.untangle.core.ui.jank

import androidx.metrics.performance.FrameData
import com.google.common.truth.Truth.assertThat
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import org.junit.Test

class JankReporterTest {

    private val snapshots = mutableListOf<JankSnapshot>()
    private val jankReporter = JankReporter(mockk<JankReport> {
        every { report(capture(snapshots)) } just Runs
    })

    @Test
    fun `Chat 종료는 아래 Home을 반환하고 이후 프레임을 Home으로 보고한다`() {
        jankReporter.onPageEnter("Home")
        jankReporter.onPageEnter("Chat")
        jankReporter.onFrame(frame())

        val remainingPage = jankReporter.onPageExit("Chat")

        assertThat(remainingPage).isEqualTo("Home")
        assertThat(snapshots.single().page).isEqualTo("Chat")
        assertReportedPage("Home")
    }

    @Test
    fun `루트 종료는 태그 제거를 위한 null을 반환하고 이후 프레임은 unknown이다`() {
        jankReporter.onPageEnter("Home")
        jankReporter.onPageEnter("Chat")
        jankReporter.onPageExit("Chat")

        val remainingPage = jankReporter.onPageExit("Home")

        assertThat(remainingPage).isNull()
        assertReportedPage("unknown")
    }

    @Test
    fun `아래 Home이 먼저 종료돼도 Chat을 반환하고 이후 프레임을 Chat으로 보고한다`() {
        jankReporter.onPageEnter("Home")
        jankReporter.onPageEnter("Chat")

        val remainingPage = jankReporter.onPageExit("Home")

        assertThat(remainingPage).isEqualTo("Chat")
        assertReportedPage("Chat")
        assertThat(jankReporter.onPageExit("Chat")).isNull()
    }

    @Test
    fun `동일 이름 중첩은 마지막 항목만 제거해 아래 페이지를 보존한다`() {
        jankReporter.onPageEnter("Home")
        jankReporter.onPageEnter("Chat")
        jankReporter.onPageEnter("Home")

        assertThat(jankReporter.onPageExit("Home")).isEqualTo("Chat")
        assertReportedPage("Chat")
        assertThat(jankReporter.onPageExit("Chat")).isEqualTo("Home")
        assertReportedPage("Home")
        assertThat(jankReporter.onPageExit("Home")).isNull()
    }

    @Test
    fun `스택에 없는 페이지의 종료는 현재 페이지를 보존한다`() {
        jankReporter.onPageEnter("Home")
        jankReporter.onPageEnter("Chat")

        assertThat(jankReporter.onPageExit("Settings")).isEqualTo("Chat")
        assertReportedPage("Chat")
    }

    private fun assertReportedPage(page: String) {
        jankReporter.onFrame(frame())
        jankReporter.onAppBackground()

        assertThat(snapshots.last().page).isEqualTo(page)
        assertThat(snapshots.last().reason).isEqualTo(JankSnapshot.Reason.BACKGROUND)
        assertThat(snapshots.last().totalFrames).isEqualTo(1)
    }

    private fun frame() = FrameData(
        frameStartNanos = 0L,
        frameDurationUiNanos = 16_000_000L,
        isJank = false,
        states = emptyList(),
    )
}
