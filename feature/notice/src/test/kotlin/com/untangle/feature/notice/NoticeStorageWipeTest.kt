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
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
        val store = store(authState)
        db.noticeDao().replaceNotices(listOf(noticeEntity()))

        NoticeStorageWipe(tokenManager(authState), store, backgroundScope).start()
        runCurrent()

        assertThat(db.noticeDao().observeNotices().first()).isNotEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices().first()).isTrue()
    }

    @Test
    fun `Authenticated keeps stored notices and fetched marker`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val store = store(authState)
        db.noticeDao().replaceNotices(listOf(noticeEntity()))

        NoticeStorageWipe(tokenManager(authState), store, backgroundScope).start()
        runCurrent()

        assertThat(db.noticeDao().observeNotices().first()).isNotEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices().first()).isTrue()
    }

    @Test
    fun `initial Unauthenticated clears stored notices and fetched marker`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
        val store = store(authState)
        db.noticeDao().replaceNotices(listOf(noticeEntity()))

        NoticeStorageWipe(tokenManager(authState), store, backgroundScope).start()
        runCurrent()

        assertThat(db.noticeDao().observeNotices().first()).isEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices().first()).isFalse()
    }

    @Test
    fun `transition to Unauthenticated clears stored notices and fetched marker`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val store = store(authState)
        db.noticeDao().replaceNotices(listOf(noticeEntity()))
        NoticeStorageWipe(tokenManager(authState), store, backgroundScope).start()
        runCurrent()

        authState.value = AuthState.Unauthenticated
        runCurrent()

        assertThat(db.noticeDao().observeNotices().first()).isEmpty()
        assertThat(db.noticeDao().observeHasFetchedNotices().first()).isFalse()
    }

    private fun store(authState: MutableStateFlow<AuthState>): NoticeLocalStore =
        NoticeLocalStore(tokenManager(authState), db, db.noticeDao())

    private fun tokenManager(authState: MutableStateFlow<AuthState>): TokenManager = mockk {
        every { this@mockk.authState } returns authState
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
}
