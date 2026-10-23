package com.untangle.feature.chat.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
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
class ChatHistoryCleanerTest {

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

    @Test
    fun `clear는 포인터와 메시지를 비운다`() = runTest {
        dao.upsertPointer(ChatPointerEntity(kind = KIND, conversationId = "A", serverSessionId = "s1", turnSeq = 0))
        dao.append("A", "m0", "payload-m0")

        ChatHistoryCleaner(db, mockk(relaxed = true)).clear()

        assertThat(dao.observePointer(KIND).first()).isNull()
        assertThat(dao.observeNewest("A", limit = 10).first()).isEmpty()
    }

    @Test
    fun `삭제 실패를 호출자에게 전달한다`() = runTest {
        val failing: ChatDatabase = mockk { every { clearAllTables() } throws IllegalStateException("disk") }

        assertThat(runCatching { ChatHistoryCleaner(failing, mockk(relaxed = true)).clear() }.isFailure).isTrue()
    }

    private companion object {
        const val KIND = 1
    }
}
