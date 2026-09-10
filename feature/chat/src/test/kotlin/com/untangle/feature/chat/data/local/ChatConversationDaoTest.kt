package com.untangle.feature.chat.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric 4.14.1은 SDK <= 35만 지원하는데 compileSdk는 36이다 — @Config 없이 부팅하면 실패한다.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatConversationDaoTest {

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

    private fun messages(sessionId: String, vararg texts: String) =
        texts.mapIndexed { index, text ->
            ChatMessageEntity(sessionId = sessionId, seq = index, id = "msg-$index", fromUser = index % 2 == 0, text = text)
        }

    @Test
    fun replace_thenGetSessionAndGetMessages_returnsWhatWasWrittenInOrder() = runTest {
        val session = ChatSessionEntity(sessionId = "s1", turnSeq = 2)
        val rows = messages("s1", "hi", "hello")

        dao.replace(session, rows)

        assertThat(dao.getSession()).isEqualTo(session)
        assertThat(dao.getMessages()).containsExactly(rows[0], rows[1]).inOrder()
    }

    @Test
    fun replace_calledTwice_doesNotKeepTheFirstMessages() = runTest {
        dao.replace(ChatSessionEntity(sessionId = "s1", turnSeq = 1), messages("s1", "first"))

        val second = messages("s1", "second", "third")
        dao.replace(ChatSessionEntity(sessionId = "s1", turnSeq = 2), second)

        assertThat(dao.getMessages()).containsExactly(second[0], second[1]).inOrder()
    }

    @Test
    fun clearSessionId_dropsOnlyTheSessionId_clearDropsEverything() = runTest {
        val rows = messages("s1", "hi")
        dao.replace(ChatSessionEntity(sessionId = "s1", turnSeq = 1), rows)

        dao.clearSessionId()

        assertThat(dao.getSession()?.sessionId).isNull()
        assertThat(dao.getMessages()).containsExactly(rows[0])

        dao.clear()

        assertThat(dao.getSession()).isNull()
        assertThat(dao.getMessages()).isEmpty()
    }
}
