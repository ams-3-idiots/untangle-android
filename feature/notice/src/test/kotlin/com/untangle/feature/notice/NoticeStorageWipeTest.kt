package com.untangle.feature.notice

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.feature.notice.data.local.NoticeDatabase
import com.untangle.feature.notice.data.local.NoticeDao
import com.untangle.feature.notice.data.local.NoticeEntity
import com.untangle.feature.notice.data.local.NoticeLocalStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoticeStorageWipeTest {

    private lateinit var db: NoticeDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            NoticeDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `Loading keeps stored notices and fetched marker`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Loading)
        val sessionInstanceId = MutableStateFlow<String?>(SESSION_A)
        val store = store(authState, sessionInstanceId)
        db.noticeDao().replaceNotices(SESSION_A, listOf(noticeEntity()))

        NoticeStorageWipe(tokenManager(authState, sessionInstanceId), store, backgroundScope).start()
        runCurrent()

        assertThat(db.noticeDao().observeNotices(SESSION_A).first()).isNotEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices(SESSION_A).first()).isTrue()
    }

    @Test
    fun `initial Unauthenticated clears stored notices and fetched marker`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
        val sessionInstanceId = MutableStateFlow<String?>(null)
        val store = store(authState, sessionInstanceId)
        db.noticeDao().replaceNotices(SESSION_A, listOf(noticeEntity()))

        NoticeStorageWipe(tokenManager(authState, sessionInstanceId), store, backgroundScope).start()
        runCurrent()

        assertThat(db.noticeDao().observeNotices(SESSION_A).first()).isEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices(SESSION_A).first()).isFalse()
    }

    @Test
    fun `logout and new session request reconciliation even when intermediate state is conflated`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val sessionInstanceId = MutableStateFlow<String?>(SESSION_A)
        val store: NoticeLocalStore = mockk()
        coEvery { store.reconcileAccountState() } returns Unit
        NoticeStorageWipe(tokenManager(authState, sessionInstanceId), store, backgroundScope).start()
        runCurrent()

        sessionInstanceId.value = null
        authState.value = AuthState.Unauthenticated
        sessionInstanceId.value = SESSION_B
        authState.value = AuthState.Authenticated
        runCurrent()

        coVerify(atLeast = 2) { store.reconcileAccountState() }
    }

    @Test
    fun `new process hides and clears storage from the previous session`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val sessionInstanceId = MutableStateFlow<String?>(SESSION_B)
        db.noticeDao().replaceNotices(SESSION_A, listOf(noticeEntity()))
        val recreatedStore = store(authState, sessionInstanceId)

        assertThat(recreatedStore.observeNotices().first()).isEmpty()
        assertThat(recreatedStore.observeHasFetchedNotices().first()).isFalse()

        recreatedStore.reconcileAccountState()

        assertThat(db.noticeDao().observeNotices(SESSION_A).first()).isEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices(SESSION_A).first()).isFalse()
    }

    @Test
    fun `failed reconciliation is retried`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
        val sessionInstanceId = MutableStateFlow<String?>(null)
        val store: NoticeLocalStore = mockk()
        coEvery { store.reconcileAccountState() } throws IOException("busy") andThen Unit

        NoticeStorageWipe(tokenManager(authState, sessionInstanceId), store, backgroundScope).start()
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()

        coVerify(exactly = 2) { store.reconcileAccountState() }
    }

    @Test
    fun `failed unauthenticated clear is still required after the same account reauthenticates`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val sessionInstanceId = MutableStateFlow<String?>(SESSION_A)
        val failingDb: NoticeDatabase = mockk()
        coEvery { failingDb.clearAllTables() } throws IOException("busy") andThen Unit
        val noticeDao: NoticeDao = mockk(relaxed = true)
        coEvery { noticeDao.fetchedSessionInstanceId() } returns SESSION_A
        val store = NoticeLocalStore(
            tokenManager(authState, sessionInstanceId),
            failingDb,
            noticeDao,
        )
        sessionInstanceId.value = null
        authState.value = AuthState.Unauthenticated

        assertThat(runCatching { store.reconcileAccountState() }.isFailure).isTrue()
        sessionInstanceId.value = SESSION_B
        authState.value = AuthState.Authenticated

        store.reconcileAccountState()
        coVerify(exactly = 2) { failingDb.clearAllTables() }
    }

    private fun store(
        authState: MutableStateFlow<AuthState>,
        sessionInstanceId: MutableStateFlow<String?>,
    ): NoticeLocalStore = NoticeLocalStore(tokenManager(authState, sessionInstanceId), db, db.noticeDao())

    private fun tokenManager(
        authState: MutableStateFlow<AuthState>,
        sessionInstanceId: MutableStateFlow<String?>,
    ): TokenManager = mockk {
        every { this@mockk.authState } returns authState
        every { this@mockk.sessionInstanceId } returns sessionInstanceId
        every { authenticatedSessionInstanceId() } answers {
            sessionInstanceId.value.takeIf { authState.value == AuthState.Authenticated }
        }
    }

    private fun noticeEntity() = NoticeEntity(
        id = "9a0c7a26-98b1-49d6-927f-3656edb946db",
        title = "title",
        body = "body",
        imageUrl = null,
        createdAtEpochMillis = 1L,
        isPersonal = false,
        isRead = false,
    )

    private companion object {
        const val SESSION_A = "session-a"
        const val SESSION_B = "session-b"
    }
}
