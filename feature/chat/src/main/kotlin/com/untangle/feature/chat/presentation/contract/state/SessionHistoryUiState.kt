package com.untangle.feature.chat.presentation.contract.state

import com.untangle.feature.chat.domain.model.SessionHistoryWindow

internal data class SessionHistoryUiState(
    val conversationId: String? = null,
    val serverSessionId: String? = null,
    val turnSeq: Int = 0,
    val history: List<MessageUiState> = emptyList(),
    val historySeqs: List<Int> = emptyList(),
)

internal fun SessionHistoryWindow.toUiState(): SessionHistoryUiState {
    val rows = messages.mapNotNull { row -> row.toUiState()?.let { row.seq to it } }
    return SessionHistoryUiState(
        conversationId = conversationId,
        serverSessionId = serverSessionId,
        turnSeq = turnSeq,
        history = rows.map { it.second },
        historySeqs = rows.map { it.first },
    )
}
