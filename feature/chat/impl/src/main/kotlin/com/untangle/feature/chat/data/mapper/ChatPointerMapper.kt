package com.untangle.feature.chat.data.mapper

import com.untangle.feature.chat.data.local.ChatMessageEntity
import com.untangle.feature.chat.data.local.ChatPointerEntity
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow

internal fun ChatPointerEntity.toWindow(newestFirst: List<ChatMessageEntity>) = SessionHistoryWindow(
    conversationId = conversationId,
    serverSessionId = serverSessionId,
    turnSeq = turnSeq,
    messages = newestFirst.reversed().map { StoredRow(it.seq, StoredMessage(it.messageId, it.payload)) },
)
