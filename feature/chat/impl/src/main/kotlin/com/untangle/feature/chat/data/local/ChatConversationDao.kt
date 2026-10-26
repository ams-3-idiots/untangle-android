package com.untangle.feature.chat.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.untangle.feature.chat.domain.model.StoredMessage
import kotlinx.coroutines.flow.Flow

//todo ChatDao로 네이밍 수정해줘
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

    // conversation_id != 새 id로 지우면 다른 kind의 포인터가 가리키는 행까지 지운다.
    @Query("DELETE FROM chat_messages WHERE conversation_id NOT IN (SELECT conversation_id FROM chat_pointer)")
    suspend fun deleteUnpointedMessages()

    @Transaction
    suspend fun start(pointer: ChatPointerEntity, seed: List<ChatMessageEntity>) {
        insert(seed)
        upsertPointer(pointer)
        deleteUnpointedMessages()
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

    /** 한 응답의 AI 행과 카드 행은 전부 저장되거나 하나도 저장되지 않는다. */
    @Transaction
    suspend fun appendMessageGroup(conversationId: String, messages: List<StoredMessage>) {
        messages.forEach { append(conversationId, it.messageId, it.payload) }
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

    @Transaction
    suspend fun updateAndDeleteLast(
        conversationId: String,
        messageId: String,
        payload: String,
        rejectedPayload: String,
    ) {
        updatePayload(conversationId, messageId, payload)
        deleteLast(conversationId, rejectedPayload)
    }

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
