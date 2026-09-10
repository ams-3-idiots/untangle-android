package com.untangle.feature.chat.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** 행 하나만 두는 테이블 — `key = 1`이 "보관은 지금 세션 하나뿐"을 스키마로 고정한다. */
@Entity(tableName = "chat_session")
internal data class ChatSessionEntity(
    @PrimaryKey @ColumnInfo(name = "key") val key: Int = 1,
    @ColumnInfo(name = "session_id") val sessionId: String?,
    @ColumnInfo(name = "turn_seq") val turnSeq: Int,
)
