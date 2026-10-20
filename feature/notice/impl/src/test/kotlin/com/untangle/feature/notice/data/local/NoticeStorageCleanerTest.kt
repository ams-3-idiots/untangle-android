package com.untangle.feature.notice.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoticeStorageCleanerTest {

    private lateinit var db: NoticeDatabase
    private val tokenManager: TokenManager = mockk {
        every { authState } returns MutableStateFlow<AuthState>(AuthState.Unauthenticated)
    }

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
    fun `clear는 저장된 소식을 비운다`() = runTest {
        db.noticeDao().replaceNotices(listOf(noticeEntity()))

        NoticeStorageCleaner(NoticeLocalStore({ tokenManager }, db, db.noticeDao())).clear()

        assertThat(db.noticeDao().observeNotices().first()).isEmpty()
    }

    @Test
    fun `삭제 실패를 호출자에게 전달한다`() = runTest {
        val failing: NoticeDatabase = mockk { every { clearAllTables() } throws IllegalStateException("disk") }

        assertThat(runCatching { NoticeStorageCleaner(NoticeLocalStore({ tokenManager }, failing, db.noticeDao())).clear() }.isFailure).isTrue()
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
