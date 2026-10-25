package com.untangle.feature.chat.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
internal interface ChatConversationDao {

    @Query("SELECT * FROM chat_pointer WHERE kind = :kind")
    fun observePointer(kind: Int): Flow<ChatPointerEntity?>

    @Query("SELECT * FROM chat_messages WHERE conversation_id = :conversationId ORDER BY seq DESC LIMIT :limit")
    fun observeNewest(conversationId: String, limit: Int): Flow<List<ChatMessageEntity>>

    @Upsert
    suspend fun upsertPointer(pointer: ChatPointerEntity)

    @Insert
    suspend fun insert(rows: List<ChatMessageEntity>)

    @Query("SELECT MAX(seq) FROM chat_messages WHERE conversation_id = :conversationId")
    suspend fun maxSeq(conversationId: String): Int?

    @Transaction
    suspend fun start(pointer: ChatPointerEntity, seed: List<ChatMessageEntity>) {
        insert(seed)
        upsertPointer(pointer)
    }

    @Transaction
    suspend fun append(conversationId: String, messageId: String, payload: String) {
        val seq = (maxSeq(conversationId) ?: -1) + 1
        insert(
            listOf(
                ChatMessageEntity(conversationId = conversationId, seq = seq, messageId = messageId, payload = payload),
            ),
        )
    }

    @Query(
        "UPDATE chat_messages SET payload = :payload " +
            "WHERE conversation_id = :conversationId AND message_id = :messageId AND payload != :payload",
    )
    suspend fun updatePayload(conversationId: String, messageId: String, payload: String): Int

    @Query(
        "DELETE FROM chat_messages WHERE conversation_id = :conversationId AND seq = " +
            "(SELECT MAX(seq) FROM chat_messages WHERE conversation_id = :conversationId AND payload = :payload)",
    )
    suspend fun deleteLast(conversationId: String, payload: String)

    @Query("UPDATE chat_pointer SET server_session_id = :serverSessionId WHERE conversation_id = :conversationId")
    suspend fun setServerSession(conversationId: String, serverSessionId: String?)

    @Query("UPDATE chat_pointer SET turn_seq = :turnSeq WHERE conversation_id = :conversationId")
    suspend fun setTurnSeq(conversationId: String, turnSeq: Int)

    @Upsert
    suspend fun upsertProposalResult(result: ChatProposalResultEntity)

    @Query("SELECT * FROM chat_proposal_results WHERE session_id = :sessionId")
    suspend fun proposalResults(sessionId: String): List<ChatProposalResultEntity>

    @Query("DELETE FROM chat_proposal_results WHERE session_id != :sessionId")
    suspend fun deleteOtherSessionResults(sessionId: String)

    @Query("DELETE FROM chat_proposal_results WHERE proposal_id IN (:proposalIds)")
    suspend fun deleteProposalResults(proposalIds: List<String>)

    /** 보낸 값 그대로인 행만 지운다 — 요청 대기 중 같은 id에 덮어쓴 결과(되돌리기)는 다음 요청에 실려야 한다. */
    @Transaction
    suspend fun deleteSentProposalResults(sessionId: String, sent: List<ChatProposalResultEntity>) {
        deleteOtherSessionResults(sessionId)
        val unchanged = proposalResults(sessionId).filter { it in sent }.map { it.proposalId }
        if (unchanged.isNotEmpty()) deleteProposalResults(unchanged)
    }
}
