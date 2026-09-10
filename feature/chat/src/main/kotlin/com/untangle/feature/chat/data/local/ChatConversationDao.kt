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

    @Query("DELETE FROM chat_session")
    suspend fun deleteSession()

    @Query("UPDATE chat_session SET expired = 1")
    suspend fun markExpired()

    @Transaction
    suspend fun replace(session: ChatSessionEntity, messages: List<ChatMessageEntity>) {
        upsertSession(session)
        deleteMessages(session.sessionId)
        insertMessages(messages)
    }
}
