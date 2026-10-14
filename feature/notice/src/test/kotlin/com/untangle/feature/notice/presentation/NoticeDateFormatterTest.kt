package com.untangle.feature.notice.presentation

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class NoticeDateFormatterTest {

    private val seoul = ZoneId.of("Asia/Seoul")

    @Test
    fun `목록 날짜는 기기 시간대의 월과 일만 표시한다`() {
        val instant = Instant.parse("2026-09-29T15:30:00Z")

        assertThat(instant.toNoticeListDate("M월 d일", seoul)).isEqualTo("9월 30일")
    }

    @Test
    fun `상세 날짜는 기기 시간대의 연도와 월과 일을 표시한다`() {
        val instant = Instant.parse("2026-09-29T15:30:00Z")

        assertThat(instant.toNoticeDetailDate("yyyy년 M월 d일", seoul))
            .isEqualTo("2026년 9월 30일")
    }
}
