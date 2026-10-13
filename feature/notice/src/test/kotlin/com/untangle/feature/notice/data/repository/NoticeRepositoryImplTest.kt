package com.untangle.feature.notice.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.notice.data.remote.datasource.NoticeRemoteDataSource
import com.untangle.feature.notice.data.remote.dto.NoticeDto
import com.untangle.feature.notice.data.remote.dto.NoticeResponseDto
import com.untangle.feature.notice.domain.model.Notice
import com.untangle.feature.notice.domain.model.NoticeFetchFailureReason
import com.untangle.feature.notice.domain.model.NoticeFetchResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.util.concurrent.CancellationException

class NoticeRepositoryImplTest {

    private val noticeRemoteDataSource = mockk<NoticeRemoteDataSource>()
    private val noticeRepository = NoticeRepositoryImpl(noticeRemoteDataSource)

    @Test
    fun `fetch decodes the returned notices with one remote call`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns NoticeResponseDto(
            notices = listOf(validNoticeDto()),
        )

        val result = noticeRepository.fetchNotices()

        assertThat(result).isEqualTo(
            NoticeFetchResult.Success(
                listOf(
                    Notice(
                        id = NOTICE_ID,
                        title = "title",
                        body = "body",
                        imageUrl = "https://example.com/image.png",
                        createdAt = Instant.parse("2026-10-13T00:00:00Z"),
                        isPersonal = true,
                    ),
                ),
            ),
        )
        coVerify(exactly = 1) { noticeRemoteDataSource.getNotices() }
    }

    @Test
    fun `empty notices is a successful empty list`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns NoticeResponseDto(emptyList())

        assertThat(noticeRepository.fetchNotices()).isEqualTo(NoticeFetchResult.Success(emptyList()))
    }

    @Test
    fun `partially valid response keeps its valid notices`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns NoticeResponseDto(
            notices = listOf(NoticeDto(), validNoticeDto()),
        )

        val result = noticeRepository.fetchNotices()

        assertThat(result).isInstanceOf(NoticeFetchResult.Success::class.java)
        assertThat((result as NoticeFetchResult.Success).notices.map { it.id })
            .containsExactly(NOTICE_ID)
    }

    @Test
    fun `null notices is invalid response`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns NoticeResponseDto()

        assertThat(noticeRepository.fetchNotices()).isEqualTo(
            NoticeFetchResult.Failure(NoticeFetchFailureReason.INVALID_RESPONSE),
        )
    }

    @Test
    fun `all invalid notices is invalid response`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns NoticeResponseDto(listOf(NoticeDto()))

        assertThat(noticeRepository.fetchNotices()).isEqualTo(
            NoticeFetchResult.Failure(NoticeFetchFailureReason.INVALID_RESPONSE),
        )
    }

    @Test
    fun `HTTP exception becomes remote failure`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } throws HttpResponseException(
            status = HttpResponseStatus.ServiceUnavailable,
            rawCode = 503,
            errorRequestUrl = "https://example.com/api/v1/notices",
        )

        assertThat(noticeRepository.fetchNotices()).isEqualTo(
            NoticeFetchResult.Failure(NoticeFetchFailureReason.REMOTE),
        )
    }

    @Test
    fun `IO exception becomes offline failure`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } throws IOException("offline")

        assertThat(noticeRepository.fetchNotices()).isEqualTo(
            NoticeFetchResult.Failure(NoticeFetchFailureReason.OFFLINE),
        )
    }

    @Test
    fun `unexpected exception becomes unknown failure`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } throws IllegalStateException("missing body")

        assertThat(noticeRepository.fetchNotices()).isEqualTo(
            NoticeFetchResult.Failure(NoticeFetchFailureReason.UNKNOWN),
        )
    }

    @Test
    fun `cancellation is rethrown unchanged`() = runTest {
        val cancellation = CancellationException("cancelled")
        coEvery { noticeRemoteDataSource.getNotices() } throws cancellation

        val result = runCatching { noticeRepository.fetchNotices() }

        assertThat(result.exceptionOrNull()).isSameInstanceAs(cancellation)
    }

    private fun validNoticeDto() = NoticeDto(
        id = NOTICE_ID,
        title = "title",
        body = "body",
        imageUrl = "https://example.com/image.png",
        createdAt = "2026-10-13T09:00:00+09:00",
        personal = true,
    )

    private companion object {
        const val NOTICE_ID = "9a0c7a26-98b1-49d6-927f-3656edb946db"
    }
}
