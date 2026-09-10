package com.untangle.feature.chat.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Dao
internal interface ChatConversationDao {

    @Query("SELECT * FROM chat_session WHERE `key` = 1")
    suspend fun getSession(): ChatSessionEntity?

    @Query("SELECT * FROM chat_messages WHERE session_id = :sessionId ORDER BY seq")
    suspend fun getMessages(sessionId: String): List<ChatMessageEntity>

    @Upsert
    suspend fun upsertSession(session: ChatSessionEntity)

    @Insert
    suspend fun insertMessages(rows: List<ChatMessageEntity>)

    @Query("DELETE FROM chat_messages WHERE session_id = :sessionId")
    suspend fun deleteMessages(sessionId: String)

    /** 포인터 행만 지운다 — 그 세션의 [ChatMessageEntity] 행은 남는다. */
    @Query("DELETE FROM chat_session")
    suspend fun deleteSession()

    @Query("UPDATE chat_session SET expired = 1")
    suspend fun markExpired()

    /** 전체 교체 — 포인터가 가리키는 세션의 메시지만 지우고 다시 넣는다. 다른 세션의 행은 그대로. */
    @Transaction
    suspend fun replace(session: ChatSessionEntity, messages: List<ChatMessageEntity>) {
        upsertSession(session)
        deleteMessages(session.sessionId)
        insertMessages(messages)
    }
}
