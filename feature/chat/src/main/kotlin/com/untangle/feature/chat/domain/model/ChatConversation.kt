package com.untangle.feature.chat.domain.model

internal enum class ConversationKind { CHAT, ONBOARDING }

/** [payload]는 presentation이 직렬화한 문자열이다 — 데이터 층은 해석하지 않는다. */
internal data class StoredMessage(val messageId: String, val payload: String)

/** [seq]는 대화 안에서 단조 증가하는 자리 번호다. */
internal data class StoredRow(val seq: Int, val messageId: String, val payload: String)

internal data class ConversationWindow(
    val conversationId: String,
    val serverSessionId: String?,
    val turnSeq: Int,
    /** 시간순(오래된 것 → 최신). 최근 limit개만. */
    val messages: List<StoredRow>,
    val hasMore: Boolean,
)
