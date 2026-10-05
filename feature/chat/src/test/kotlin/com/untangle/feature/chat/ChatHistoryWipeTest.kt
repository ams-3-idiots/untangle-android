package com.untangle.feature.chat

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.feature.chat.data.local.ChatConversationDao
import com.untangle.feature.chat.data.local.ChatDatabase
import com.untangle.feature.chat.data.local.ChatPointerEntity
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
class ChatHistoryWipeTest {

    private lateinit var db: ChatDatabase
    private lateinit var dao: ChatConversationDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            ChatDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.conversationDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun seed() {
        dao.upsertPointer(ChatPointerEntity(kind = KIND, conversationId = "A", serverSessionId = "s1", turnSeq = 0))
        dao.append("A", "m0", "payload-m0")
    }

    @Test
    fun `Loading이면 포인터와 메시지가 남는다`() = runTest {
        seed()
        val tokenManager: TokenManager = mockk {
            every { authState } returns MutableStateFlow<AuthState>(AuthState.Loading)
        }

        ChatHistoryWipe(tokenManager, db, backgroundScope).start()
        runCurrent()

        assertThat(dao.observePointer(KIND).first()).isNotNull()
        assertThat(dao.observeNewest("A", limit = 10).first()).isNotEmpty()
    }

    @Test
    fun `Authenticated면 포인터와 메시지가 남는다`() = runTest {
        seed()
        val tokenManager: TokenManager = mockk {
            every { authState } returns MutableStateFlow<AuthState>(AuthState.Authenticated)
        }

        ChatHistoryWipe(tokenManager, db, backgroundScope).start()
        runCurrent()

        assertThat(dao.observePointer(KIND).first()).isNotNull()
        assertThat(dao.observeNewest("A", limit = 10).first()).isNotEmpty()
    }

    @Test
    fun `처음부터 Unauthenticated면 포인터와 메시지가 비워진다`() = runTest {
        // 전이가 아니라 상태로 판정한다 — 관찰을 시작할 때 이미 세션이 없어도 비운다.
        seed()
        val tokenManager: TokenManager = mockk {
            every { authState } returns MutableStateFlow<AuthState>(AuthState.Unauthenticated)
        }

        ChatHistoryWipe(tokenManager, db, backgroundScope).start()
        runCurrent()

        assertThat(dao.observePointer(KIND).first()).isNull()
        assertThat(dao.observeNewest("A", limit = 10).first()).isEmpty()
    }

    private companion object {
        const val KIND = 1
    }
}
