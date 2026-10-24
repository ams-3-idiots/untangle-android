package com.untangle.feature.chat.presentation.contract.state

import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.presentation.contract.constants.isRetired

/** [history]는 그리는 행만 담는다 — 그리지 않는 옛 행([isRetired])은 빠지지만 [empty]·[retiredOnly]는 저장 행 전부로 센다. */
internal data class SessionHistoryUiState(
    val conversationId: String? = null,
    val serverSessionId: String? = null,
    val turnSeq: Int = 0,
    val history: List<MessageUiState> = emptyList(),
    val historySeqs: List<Int> = emptyList(),
    val empty: Boolean = true,
    /** 이 대화는 이어 쓰지 않고 새 대화를 연다 — 그리지 않는 행만 있으면 인사도 칩도 없는 빈 화면이 된다. */
    val retiredOnly: Boolean = false,
)

internal fun SessionHistoryWindow.toUiState(): SessionHistoryUiState {
    val rows = messages.mapNotNull { row -> row.toUiState()?.let { row.seq to it } }
    val drawn = rows.filterNot { it.second.isRetired() }
    return SessionHistoryUiState(
        conversationId = conversationId,
        serverSessionId = serverSessionId,
        turnSeq = turnSeq,
        history = drawn.map { it.second },
        historySeqs = drawn.map { it.first },
        empty = messages.isEmpty(),
        retiredOnly = messages.isNotEmpty() && rows.size == messages.size && drawn.isEmpty(),
    )
}
