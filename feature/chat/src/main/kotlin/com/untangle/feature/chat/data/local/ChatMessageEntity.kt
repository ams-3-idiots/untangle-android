package com.untangle.feature.chat.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "chat_messages",
    primaryKeys = ["conversation_id", "seq"],
    // 비고유 — 사용자 발화 행은 message_id가 빈 문자열이라 한 대화에 여럿이다.
    indices = [Index(value = ["conversation_id", "message_id"])],
)
internal data class ChatMessageEntity(
    @ColumnInfo(name = "conversation_id") val conversationId: String,
    @ColumnInfo(name = "seq") val seq: Int,
    @ColumnInfo(name = "message_id") val messageId: String,
    @ColumnInfo(name = "payload") val payload: String,
)
