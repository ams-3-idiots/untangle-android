package com.untangle.feature.notice.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.notice.data.remote.datasource.NoticeRemoteDataSource
import com.untangle.feature.notice.data.local.NoticeLocalStore
import com.untangle.feature.notice.data.remote.dto.NoticeDto
import com.untangle.feature.notice.data.remote.dto.NoticeResponseDto
import com.untangle.feature.notice.domain.model.Notice
import com.untangle.feature.notice.domain.model.NoticeFailure
import com.untangle.feature.notice.domain.model.NoticeFailureReason
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.util.concurrent.CancellationException

class NoticeRepositoryImplTest {

    private val noticeRemoteDataSource = mockk<NoticeRemoteDataSource>()
    private val noticeLocalStore = mockk<NoticeLocalStore>(relaxed = true)
    private val crashReporter = mockk<CrashReporter>(relaxed = true)
    private val noticeRepository = NoticeRepositoryImpl(noticeRemoteDataSource, noticeLocalStore, crashReporter)

    @Test
    fun `single notice observation retries a database failure and records it`() = runTest {
        val failure = IOException("disk")
        var subscriptions = 0
        every { noticeLocalStore.observeNotice(NOTICE_ID) } returns flow {
            if (subscriptions++ == 0) throw failure
            emit(storedNotice())
        }

        val observed = noticeRepository.observeNotice(NOTICE_ID).first()

        assertThat(observed).isEqualTo(storedNotice())
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `notice list observation retries a database failure and records it`() = runTest {
        val failure = IOException("disk")
        var subscriptions = 0
        every { noticeLocalStore.observeNotices() } returns flow {
            if (subscriptions++ == 0) throw failure
            emit(listOf(storedNotice()))
        }

        val observed = noticeRepository.observeNotices().first()

        assertThat(observed).containsExactly(storedNotice())
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `fetch history observation retries a database failure and records it`() = runTest {
        val failure = IOException("disk")
        var subscriptions = 0
        every { noticeLocalStore.observeHasFetchedNotices() } returns flow {
            if (subscriptions++ == 0) throw failure
            emit(true)
        }

        val observed = noticeRepository.observeHasFetchedNotices().first()

        assertThat(observed).isTrue()
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `mark read finishes the local write after caller cancellation`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var completed = false
        coEvery { noticeLocalStore.markRead(NOTICE_ID) } coAnswers {
            started.complete(Unit)
            release.await()
            completed = true
        }
        val job = launch { noticeRepository.markRead(NOTICE_ID) }
        started.await()

        job.cancel()
        release.complete(Unit)
        job.join()

        assertThat(completed).isTrue()
    }

    @Test
    fun `fetch decodes the returned notices with one remote call`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns NoticeResponseDto(
            notices = listOf(validNoticeDto()),
        )

        val result: Result<List<Notice>> = noticeRepository.fetchNotices()

        assertThat(result.getOrThrow()).containsExactly(
            Notice(
                id = NOTICE_ID,
                title = "title",
                body = "body",
                imageUrl = "https://example.com/image.png",
                createdAt = Instant.parse("2026-10-13T00:00:00Z"),
                isPersonal = true,
            ),
        )
        coVerify(exactly = 1) { noticeRemoteDataSource.getNotices() }
    }

    @Test
    fun `empty notices is a successful empty list`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns NoticeResponseDto(emptyList())

        assertThat(noticeRepository.fetchNotices().getOrThrow()).isEmpty()
    }

    @Test
    fun `partially valid response keeps its valid notices`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns NoticeResponseDto(
            notices = listOf(NoticeDto(), validNoticeDto()),
        )

        assertThat(noticeRepository.fetchNotices().getOrThrow().map { it.id })
            .containsExactly(NOTICE_ID)
    }

    @Test
    fun `null notices is invalid response`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns NoticeResponseDto()

        val failure = failure(noticeRepository.fetchNotices())

        assertThat(failure.reason).isEqualTo(NoticeFailureReason.INVALID_RESPONSE)
    }

    @Test
    fun `all invalid notices is invalid response`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns NoticeResponseDto(listOf(NoticeDto()))

        val failure = failure(noticeRepository.fetchNotices())

        assertThat(failure.reason).isEqualTo(NoticeFailureReason.INVALID_RESPONSE)
    }

    @Test
    fun `HTTP exception becomes remote failure`() = runTest {
        val exception = HttpResponseException(
            status = HttpResponseStatus.ServiceUnavailable,
            rawCode = 503,
            errorRequestUrl = "https://example.com/api/v1/notices",
        )
        coEvery { noticeRemoteDataSource.getNotices() } throws exception

        val failure = failure(noticeRepository.fetchNotices())

        assertThat(failure.reason).isEqualTo(NoticeFailureReason.REMOTE)
        assertThat(failure.cause).isSameInstanceAs(exception)
    }

    @Test
    fun `IO exception becomes offline failure`() = runTest {
        val exception = IOException("offline")
        coEvery { noticeRemoteDataSource.getNotices() } throws exception

        val failure = failure(noticeRepository.fetchNotices())

        assertThat(failure.reason).isEqualTo(NoticeFailureReason.OFFLINE)
        assertThat(failure.cause).isSameInstanceAs(exception)
    }

    @Test
    fun `unexpected exception becomes unknown failure`() = runTest {
        val exception = IllegalStateException("missing body")
        coEvery { noticeRemoteDataSource.getNotices() } throws exception

        val failure = failure(noticeRepository.fetchNotices())

        assertThat(failure.reason).isEqualTo(NoticeFailureReason.UNKNOWN)
        assertThat(failure.cause).isSameInstanceAs(exception)
    }

    @Test
    fun `cancellation is rethrown unchanged`() = runTest {
        val cancellation = CancellationException("cancelled")
        coEvery { noticeRemoteDataSource.getNotices() } throws cancellation

        val result = runCatching { noticeRepository.fetchNotices() }

        assertThat(result.exceptionOrNull()).isSameInstanceAs(cancellation)
    }

    private fun failure(result: Result<List<Notice>>): NoticeFailure {
        val exception = result.exceptionOrNull()
        assertThat(exception).isInstanceOf(NoticeFailure::class.java)
        return exception as NoticeFailure
    }

    private fun validNoticeDto() = NoticeDto(
        id = NOTICE_ID,
        title = "title",
        body = "body",
        imageUrl = "https://example.com/image.png",
        createdAt = "2026-10-13T09:00:00+09:00",
        personal = true,
    )

    private fun storedNotice() = Notice(
        id = NOTICE_ID,
        title = "title",
        body = "body",
        imageUrl = null,
        createdAt = Instant.parse("2026-10-13T00:00:00Z"),
        isPersonal = false,
    )

    private companion object {
        const val NOTICE_ID = "9a0c7a26-98b1-49d6-927f-3656edb946db"
    }
}
