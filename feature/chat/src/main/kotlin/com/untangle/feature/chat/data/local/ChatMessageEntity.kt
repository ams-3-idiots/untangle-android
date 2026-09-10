package com.untangle.feature.chat.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity

@Entity(tableName = "chat_messages", primaryKeys = ["session_id", "seq"])
internal data class ChatMessageEntity(
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "seq") val seq: Int,
    @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "from_user") val fromUser: Boolean,
    @ColumnInfo(name = "text") val text: String,
)
