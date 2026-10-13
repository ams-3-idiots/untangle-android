package com.untangle.feature.notice.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.feature.notice.data.local.NoticeDatabase
import com.untangle.feature.notice.data.local.NoticeLocalStore
import com.untangle.feature.notice.data.remote.datasource.NoticeRemoteDataSource
import com.untangle.feature.notice.data.remote.dto.NoticeDto
import com.untangle.feature.notice.data.remote.dto.NoticeResponseDto
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoticeRepositoryStorageTest {

    private lateinit var db: NoticeDatabase
    private lateinit var authState: MutableStateFlow<AuthState>
    private lateinit var sessionInstanceId: MutableStateFlow<String?>
    private lateinit var noticeRemoteDataSource: NoticeRemoteDataSource
    private lateinit var noticeRepository: NoticeRepositoryImpl

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            NoticeDatabase::class.java,
        ).allowMainThreadQueries().build()
        authState = MutableStateFlow(AuthState.Authenticated)
        sessionInstanceId = MutableStateFlow(SESSION_A)
        val tokenManager: TokenManager = mockk {
            every { this@mockk.authState } returns this@NoticeRepositoryStorageTest.authState
            every { this@mockk.sessionInstanceId } returns this@NoticeRepositoryStorageTest.sessionInstanceId
            every { authenticatedSessionInstanceId() } answers {
                this@NoticeRepositoryStorageTest.sessionInstanceId.value
                    .takeIf { this@NoticeRepositoryStorageTest.authState.value == AuthState.Authenticated }
            }
        }
        noticeRemoteDataSource = mockk()
        noticeRepository = NoticeRepositoryImpl(
            noticeRemoteDataSource = noticeRemoteDataSource,
            noticeLocalStore = NoticeLocalStore(tokenManager, db, db.noticeDao()),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `authenticated fetch stores notices and fetched marker`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns response(title = "first")

        noticeRepository.fetchNotices().getOrThrow()

        assertThat(noticeRepository.observeNotices().first().single().title).isEqualTo("first")
        assertThat(noticeRepository.observeHasFetchedNotices().first()).isTrue()
    }

    @Test
    fun `response arriving while unauthenticated is not stored`() = runTest {
        authState.value = AuthState.Unauthenticated
        coEvery { noticeRemoteDataSource.getNotices() } returns response(title = "previous account")

        noticeRepository.fetchNotices().getOrThrow()

        assertThat(noticeRepository.observeNotices().first()).isEmpty()
        assertThat(noticeRepository.observeHasFetchedNotices().first()).isFalse()
    }

    @Test
    fun `response from a previous session is not stored after the same account reauthenticates`() = runTest {
        val requestStarted = CompletableDeferred<Unit>()
        val releaseResponse = CompletableDeferred<Unit>()
        coEvery { noticeRemoteDataSource.getNotices() } coAnswers {
            requestStarted.complete(Unit)
            releaseResponse.await()
            response(title = "previous account")
        }
        val fetch = async { noticeRepository.fetchNotices() }
        requestStarted.await()

        authState.value = AuthState.Unauthenticated
        sessionInstanceId.value = null
        sessionInstanceId.value = SESSION_B
        authState.value = AuthState.Authenticated
        releaseResponse.complete(Unit)

        fetch.await().getOrThrow()
        assertThat(db.noticeDao().noticeCount()).isEqualTo(0)
        assertThat(db.noticeDao().fetchedSessionInstanceId()).isNull()
    }

    @Test
    fun `cached notices are hidden until a changed session instance is reconciled`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns response(title = "cached")
        noticeRepository.fetchNotices().getOrThrow()

        sessionInstanceId.value = SESSION_B

        assertThat(noticeRepository.observeNotices().first()).isEmpty()
        assertThat(noticeRepository.observeHasFetchedNotices().first()).isFalse()
    }

    @Test
    fun `failed fetch keeps the last stored notices`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns response(title = "cached")
        noticeRepository.fetchNotices().getOrThrow()
        coEvery { noticeRemoteDataSource.getNotices() } throws IOException("offline")

        val result = noticeRepository.fetchNotices()

        assertThat(result.isFailure).isTrue()
        assertThat(noticeRepository.observeNotices().first().single().title).isEqualTo("cached")
    }

    @Test
    fun `read notice stays read after a later fetch updates its contents`() = runTest {
        coEvery { noticeRemoteDataSource.getNotices() } returns response(title = "before")
        noticeRepository.fetchNotices().getOrThrow()
        noticeRepository.markRead(NOTICE_ID)
        coEvery { noticeRemoteDataSource.getNotices() } returns response(title = "after")

        noticeRepository.fetchNotices().getOrThrow()

        val notice = noticeRepository.observeNotices().first().single()
        assertThat(notice.title).isEqualTo("after")
        assertThat(notice.isRead).isTrue()
    }

    private fun response(title: String) = NoticeResponseDto(
        notices = listOf(
            NoticeDto(
                id = NOTICE_ID,
                title = title,
                body = "body",
                createdAt = "2026-10-13T09:00:00+09:00",
                personal = false,
            ),
        ),
    )

    private companion object {
        const val SESSION_A = "session-a"
        const val SESSION_B = "session-b"
        const val NOTICE_ID = "9a0c7a26-98b1-49d6-927f-3656edb946db"
    }
}
