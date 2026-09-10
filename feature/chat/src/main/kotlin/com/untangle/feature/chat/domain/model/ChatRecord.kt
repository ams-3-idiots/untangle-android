package com.untangle.feature.chat.domain.model

internal data class ChatRecord(
    val sessionId: String?,
    val turnSeq: Int,
    val messages: List<ChatRecordMessage>,
)

internal data class ChatRecordMessage(val id: String, val fromUser: Boolean, val text: String)
