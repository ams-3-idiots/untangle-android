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

    private fun session(sessionId: String, turnSeq: Int, expired: Boolean = false) =
        ChatSessionEntity(sessionId = sessionId, expired = expired, turnSeq = turnSeq)

    private fun messages(sessionId: String, vararg texts: String) =
        texts.mapIndexed { index, text ->
            ChatMessageEntity(sessionId = sessionId, seq = index, id = "msg-$index", fromUser = index % 2 == 0, text = text)
        }

    @Test
    fun replace_thenGetSessionAndGetMessages_returnsWhatWasWrittenInOrder() = runTest {
        val session = session("s1", turnSeq = 2)
        val rows = messages("s1", "hi", "hello")

        dao.replace(session, rows)

        assertThat(dao.getSession()).isEqualTo(session)
        assertThat(dao.getMessages("s1")).containsExactly(rows[0], rows[1]).inOrder()
    }

    @Test
    fun replace_calledTwice_doesNotKeepTheFirstMessages() = runTest {
        dao.replace(session("s1", turnSeq = 1), messages("s1", "first"))

        val second = messages("s1", "second", "third")
        dao.replace(session("s1", turnSeq = 2), second)

        assertThat(dao.getMessages("s1")).containsExactly(second[0], second[1]).inOrder()
    }

    /** 새로고침(포인터를 다른 세션으로 옮김) 뒤에도 옛 세션의 행은 지워지지 않는다. */
    @Test
    fun replace_forANewSession_doesNotDeleteAnotherSessionsRows() = runTest {
        val rowsA = messages("A", "옛 세션")
        dao.replace(session("A", turnSeq = 1), rowsA)

        val rowsB = messages("B", "새 세션")
        dao.replace(session("B", turnSeq = 1), rowsB)

        assertThat(dao.getMessages("A")).containsExactly(rowsA[0])
        assertThat(dao.getMessages("B")).containsExactly(rowsB[0])
    }

    @Test
    fun deleteSession_dropsOnlyThePointer_theSessionsMessagesRemain() = runTest {
        val rows = messages("A", "hi")
        dao.replace(session("A", turnSeq = 1), rows)

        dao.deleteSession()

        assertThat(dao.getSession()).isNull()
        assertThat(dao.getMessages("A")).containsExactly(rows[0])
    }

    @Test
    fun markExpired_flagsThePointerWithoutTouchingMessages() = runTest {
        val rows = messages("A", "hi")
        dao.replace(session("A", turnSeq = 1), rows)

        dao.markExpired()

        assertThat(dao.getSession()?.expired).isTrue()
        assertThat(dao.getMessages("A")).containsExactly(rows[0])
    }
}
