package com.untangle.feature.chat.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 행 하나만 두는 테이블 — `key = 1`이 "포인터는 하나뿐"을 스키마로 고정한다. 화면이 가리키는
 * 지금 세션의 **포인터**일 뿐, 세션의 메시지는 [ChatMessageEntity]에 `session_id`로 남아 이
 * 행이 지워지거나 다른 세션을 가리켜도 사라지지 않는다.
 */
@Entity(tableName = "chat_session")
internal data class ChatSessionEntity(
    @PrimaryKey @ColumnInfo(name = "key") val key: Int = 1,
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "expired") val expired: Boolean,
    @ColumnInfo(name = "turn_seq") val turnSeq: Int,
)
