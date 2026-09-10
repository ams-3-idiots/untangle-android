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

    @Query("SELECT * FROM chat_messages ORDER BY seq")
    suspend fun getMessages(): List<ChatMessageEntity>

    @Upsert
    suspend fun upsertSession(session: ChatSessionEntity)

    @Insert
    suspend fun insertMessages(rows: List<ChatMessageEntity>)

    @Query("DELETE FROM chat_messages")
    suspend fun deleteMessages()

    @Query("DELETE FROM chat_session")
    suspend fun deleteSession()

    @Query("UPDATE chat_session SET session_id = NULL")
    suspend fun clearSessionId()

    /** 전체 교체 — 보관은 세션 하나라 부분 갱신 대신 지우고 다시 넣는다. */
    @Transaction
    suspend fun replace(session: ChatSessionEntity, messages: List<ChatMessageEntity>) {
        upsertSession(session)
        deleteMessages()
        insertMessages(messages)
    }

    @Transaction
    suspend fun clear() {
        deleteSession()
        deleteMessages()
    }
}
