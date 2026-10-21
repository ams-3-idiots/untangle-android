package com.untangle.feature.chat.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

// 서버 세션은 여기에만 둔다 — 만료 뒤 새 세션이 열려도 메시지는 같은 conversation_id에 이어 쓰여
// 기록이 새 세션 아래로 다시 저장되지 않는다.
@Entity(tableName = "chat_pointer")
internal data class ChatPointerEntity(
    @PrimaryKey @ColumnInfo(name = "kind") val kind: Int,
    @ColumnInfo(name = "conversation_id") val conversationId: String,
    @ColumnInfo(name = "server_session_id") val serverSessionId: String?,
    @ColumnInfo(name = "turn_seq") val turnSeq: Int,
)
