package com.untangle.feature.notice

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.feature.notice.data.local.NoticeDatabase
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
        val userId = MutableStateFlow<String?>(null)
        val store = store(authState, userId)
        db.noticeDao().replaceNotices(ACCOUNT_A, listOf(noticeEntity()))

        NoticeStorageWipe(tokenManager(authState, userId), store, backgroundScope).start()
        runCurrent()

        assertThat(db.noticeDao().observeNotices().first()).isNotEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices().first()).isTrue()
    }

    @Test
    fun `initial Unauthenticated clears stored notices and fetched marker`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
        val userId = MutableStateFlow<String?>(null)
        val store = store(authState, userId)
        db.noticeDao().replaceNotices(ACCOUNT_A, listOf(noticeEntity()))

        NoticeStorageWipe(tokenManager(authState, userId), store, backgroundScope).start()
        runCurrent()

        assertThat(db.noticeDao().observeNotices().first()).isEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices().first()).isFalse()
    }

    @Test
    fun `transition to Unauthenticated clears stored notices and fetched marker`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val userId = MutableStateFlow<String?>(ACCOUNT_A)
        val store = store(authState, userId)
        db.noticeDao().replaceNotices(ACCOUNT_A, listOf(noticeEntity()))
        NoticeStorageWipe(tokenManager(authState, userId), store, backgroundScope).start()
        runCurrent()

        authState.value = AuthState.Unauthenticated
        userId.value = null
        runCurrent()

        assertThat(db.noticeDao().observeNotices().first()).isEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices().first()).isFalse()
    }

    @Test
    fun `account change requests reconciliation even when intermediate unauthenticated state is conflated`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val userId = MutableStateFlow<String?>(ACCOUNT_A)
        val store: NoticeLocalStore = mockk()
        coEvery { store.reconcileAccountState() } returns Unit
        NoticeStorageWipe(tokenManager(authState, userId), store, backgroundScope).start()
        runCurrent()

        authState.value = AuthState.Unauthenticated
        userId.value = null
        userId.value = ACCOUNT_B
        authState.value = AuthState.Authenticated
        runCurrent()

        coVerify(atLeast = 2) { store.reconcileAccountState() }
    }

    @Test
    fun `reconciliation clears storage owned by a different account`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val userId = MutableStateFlow<String?>(ACCOUNT_B)
        val store = store(authState, userId)
        db.noticeDao().replaceNotices(ACCOUNT_A, listOf(noticeEntity()))

        store.reconcileAccountState()

        assertThat(db.noticeDao().observeNotices().first()).isEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices().first()).isFalse()
    }

    @Test
    fun `failed reconciliation is retried`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
        val userId = MutableStateFlow<String?>(null)
        val store: NoticeLocalStore = mockk()
        coEvery { store.reconcileAccountState() } throws IOException("busy") andThen Unit

        NoticeStorageWipe(tokenManager(authState, userId), store, backgroundScope).start()
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()

        coVerify(exactly = 2) { store.reconcileAccountState() }
    }

    private fun store(
        authState: MutableStateFlow<AuthState>,
        userId: MutableStateFlow<String?>,
    ): NoticeLocalStore = NoticeLocalStore(tokenManager(authState, userId), db, db.noticeDao())

    private fun tokenManager(
        authState: MutableStateFlow<AuthState>,
        userId: MutableStateFlow<String?>,
    ): TokenManager = mockk {
        every { this@mockk.authState } returns authState
        every { this@mockk.userId } returns userId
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
        const val ACCOUNT_A = "account-a"
        const val ACCOUNT_B = "account-b"
    }
}
