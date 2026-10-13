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
        val sessionGeneration = MutableStateFlow(0L)
        val store = store(authState, sessionGeneration)
        db.noticeDao().replaceNotices(OWNER_ID, listOf(noticeEntity()))

        NoticeStorageWipe(tokenManager(authState, sessionGeneration), store, backgroundScope).start()
        runCurrent()

        assertThat(db.noticeDao().observeNotices(OWNER_ID).first()).isNotEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices(OWNER_ID).first()).isTrue()
    }

    @Test
    fun `initial Unauthenticated clears stored notices and fetched marker`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
        val sessionGeneration = MutableStateFlow(0L)
        val store = store(authState, sessionGeneration)
        db.noticeDao().replaceNotices(OWNER_ID, listOf(noticeEntity()))

        NoticeStorageWipe(tokenManager(authState, sessionGeneration), store, backgroundScope).start()
        runCurrent()

        assertThat(db.noticeDao().observeNotices(OWNER_ID).first()).isEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices(OWNER_ID).first()).isFalse()
    }

    @Test
    fun `transition to Unauthenticated clears stored notices and fetched marker`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val sessionGeneration = MutableStateFlow(0L)
        val store = store(authState, sessionGeneration)
        db.noticeDao().replaceNotices(OWNER_ID, listOf(noticeEntity()))
        NoticeStorageWipe(tokenManager(authState, sessionGeneration), store, backgroundScope).start()
        runCurrent()

        sessionGeneration.value += 1
        authState.value = AuthState.Unauthenticated
        runCurrent()

        assertThat(db.noticeDao().observeNotices(OWNER_ID).first()).isEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices(OWNER_ID).first()).isFalse()
    }

    @Test
    fun `session change requests reconciliation even when intermediate unauthenticated state is conflated`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val sessionGeneration = MutableStateFlow(0L)
        val store: NoticeLocalStore = mockk()
        coEvery { store.reconcileAccountState() } returns Unit
        NoticeStorageWipe(tokenManager(authState, sessionGeneration), store, backgroundScope).start()
        runCurrent()

        sessionGeneration.value += 1
        authState.value = AuthState.Unauthenticated
        authState.value = AuthState.Authenticated
        runCurrent()

        coVerify(atLeast = 2) { store.reconcileAccountState() }
    }

    @Test
    fun `reconciliation clears storage after session generation changes`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val sessionGeneration = MutableStateFlow(0L)
        val store = store(authState, sessionGeneration)
        store.reconcileAccountState()
        db.noticeDao().replaceNotices(OWNER_ID, listOf(noticeEntity()))

        sessionGeneration.value += 1

        store.reconcileAccountState()

        assertThat(db.noticeDao().observeNotices(OWNER_ID).first()).isEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices(OWNER_ID).first()).isFalse()
    }

    @Test
    fun `failed reconciliation is retried`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
        val sessionGeneration = MutableStateFlow(0L)
        val store: NoticeLocalStore = mockk()
        coEvery { store.reconcileAccountState() } throws IOException("busy") andThen Unit

        NoticeStorageWipe(tokenManager(authState, sessionGeneration), store, backgroundScope).start()
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()

        coVerify(exactly = 2) { store.reconcileAccountState() }
    }

    @Test
    fun `failed unauthenticated clear is still required after the same account reauthenticates`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val sessionGeneration = MutableStateFlow(0L)
        val failingDb: NoticeDatabase = mockk()
        coEvery { failingDb.clearAllTables() } throws IOException("busy") andThen Unit
        val store = NoticeLocalStore(
            tokenManager(authState, sessionGeneration),
            failingDb,
            mockk<NoticeDao>(relaxed = true),
        )
        store.reconcileAccountState()
        sessionGeneration.value += 1
        authState.value = AuthState.Unauthenticated

        assertThat(runCatching { store.reconcileAccountState() }.isFailure).isTrue()
        authState.value = AuthState.Authenticated

        store.reconcileAccountState()
        coVerify(exactly = 2) { failingDb.clearAllTables() }
    }

    private fun store(
        authState: MutableStateFlow<AuthState>,
        sessionGeneration: MutableStateFlow<Long>,
    ): NoticeLocalStore = NoticeLocalStore(tokenManager(authState, sessionGeneration), db, db.noticeDao())

    private fun tokenManager(
        authState: MutableStateFlow<AuthState>,
        sessionGeneration: MutableStateFlow<Long>,
    ): TokenManager = mockk {
        every { this@mockk.authState } returns authState
        every { this@mockk.sessionGeneration } returns sessionGeneration
        every { authenticatedSessionGeneration() } answers {
            sessionGeneration.value.takeIf { authState.value == AuthState.Authenticated }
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
        const val OWNER_ID = "storage-owner-a"
    }
}
