package com.untangle.feature.chat.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric 4.14.1은 SDK <= 35만 지원하는데 compileSdk는 37이다 — @Config 없이 부팅하면 실패한다.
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

    private suspend fun append(conversationId: String, vararg messageIds: String) {
        messageIds.forEach { dao.append(conversationId, it, "payload-$it") }
    }

    private suspend fun rows(conversationId: String): List<ChatMessageEntity> =
        dao.observeNewest(conversationId, limit = 100).first().reversed()

    private fun row(conversationId: String, seq: Int, messageId: String, payload: String = "payload-$messageId") =
        ChatMessageEntity(conversationId = conversationId, seq = seq, messageId = messageId, payload = payload)

    private fun pointer(kind: Int, conversationId: String) =
        ChatPointerEntity(kind = kind, conversationId = conversationId, serverSessionId = null, turnSeq = 0)

    @Test
    fun append_numbersSeqFromZeroWithinEachConversation() = runTest {
        append("A", "a0", "a1", "a2")
        append("B", "b0")

        assertThat(rows("A")).containsExactly(row("A", 0, "a0"), row("A", 1, "a1"), row("A", 2, "a2")).inOrder()
        assertThat(rows("B")).containsExactly(row("B", 0, "b0"))
    }

    @Test
    fun observeNewest_returnsTheNewestRowsFirstUpToTheLimit() = runTest {
        append("A", "m0", "m1", "m2", "m3", "m4")

        assertThat(dao.observeNewest("A", limit = 3).first().map { it.seq }).containsExactly(4, 3, 2).inOrder()
    }

    @Test
    fun updatePayload_changesOnlyThatMessageInThatConversation() = runTest {
        append("A", "m0", "m1", "m2")
        append("B", "m1")

        dao.updatePayload("A", "m1", "edited")

        assertThat(rows("A")).containsExactly(
            row("A", 0, "m0"),
            row("A", 1, "m1", payload = "edited"),
            row("A", 2, "m2"),
        ).inOrder()
        assertThat(rows("B")).containsExactly(row("B", 0, "m1"))
    }

    @Test
    fun updateAndDeleteLast_rewritesTheSetAndDropsTheLastRowWithTheRejectedPayload() = runTest {
        append("A", "m0", "m1")
        dao.append("A", "", "answer")

        dao.updateAndDeleteLast("A", "m1", "closed", "answer")

        assertThat(rows("A")).containsExactly(row("A", 0, "m0"), row("A", 1, "m1", payload = "closed")).inOrder()
    }

    @Test
    fun writesAimedAtAMissingMessage_changeNothing() = runTest {
        append("A", "m0")

        dao.updatePayload("A", "missing", "x")

        assertThat(rows("A")).containsExactly(row("A", 0, "m0"))
    }

    @Test
    fun pointers_liveOnePerKind() = runTest {
        dao.upsertPointer(pointer(KIND_A, "A"))
        dao.upsertPointer(pointer(KIND_B, "B"))
        dao.upsertPointer(pointer(KIND_A, "C"))

        assertThat(dao.observePointer(KIND_A).first()?.conversationId).isEqualTo("C")
        assertThat(dao.observePointer(KIND_B).first()?.conversationId).isEqualTo("B")
    }

    @Test
    fun start_dropsTheMessagesNoPointerReachesAndKeepsOtherKinds() = runTest {
        dao.start(pointer(KIND_A, "A"), seed = emptyList())
        append("A", "a0")
        dao.start(pointer(KIND_B, "B"), seed = emptyList())
        append("B", "b0")

        dao.start(pointer(KIND_A, "C"), seed = listOf(row("C", 0, "c0")))

        assertThat(rows("A")).isEmpty()
        assertThat(rows("B")).containsExactly(row("B", 0, "b0"))
        assertThat(rows("C")).containsExactly(row("C", 0, "c0"))
    }

    private companion object {
        const val KIND_A = 1
        const val KIND_B = 2
    }

    @Test
    fun `deleteSentProposalResults keeps a result overwritten after it was sent and drops other sessions`() = runTest {
        val applied = ChatProposalResultEntity("p1", "s1", "accepted", "applied", "t1", null)
        val other = ChatProposalResultEntity("p2", "s1", "rejected", null, null, null)
        val stale = ChatProposalResultEntity("p0", "s0", "rejected", null, null, null)
        listOf(applied, other, stale).forEach { dao.upsertProposalResult(it) }
        assertThat(dao.proposalResults("s1")).containsExactly(applied, other)
        val rejected = ChatProposalResultEntity("p1", "s1", "rejected", null, null, null)
        dao.upsertProposalResult(rejected)

        dao.deleteSentProposalResults("s1", listOf(applied, other))

        assertThat(dao.proposalResults("s1")).containsExactly(rejected)
        assertThat(dao.proposalResults("s0")).isEmpty()
    }
}
