package com.untangle.feature.chat.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "chat_session")
internal data class ChatSessionEntity(
    @PrimaryKey @ColumnInfo(name = "key") val key: Int = 1,
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "expired") val expired: Boolean,
    @ColumnInfo(name = "turn_seq") val turnSeq: Int,
)
