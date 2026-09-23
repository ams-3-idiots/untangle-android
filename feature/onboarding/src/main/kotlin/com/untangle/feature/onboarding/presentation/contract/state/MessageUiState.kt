package com.untangle.feature.onboarding.presentation.contract.state

import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.feature.onboarding.R
import com.untangle.feature.onboarding.domain.model.ChangeType
import com.untangle.feature.onboarding.domain.model.ChatTurn
import com.untangle.feature.onboarding.domain.model.Task

internal sealed interface MessageUiState {

    /** [id]는 👍/신고 대상 키다 — 결과 버블은 턴마다 달라야 새 턴이 직전 턴의 표시를 물려받지 않는다. */
    data class Ai(
        val id: String,
        val text: UiText,
        val sessionId: String? = null,
        val turnIndex: Int? = null,
    ) : MessageUiState

    data class User(val text: String) : MessageUiState

    data object Typing : MessageUiState

    data object HomeCta : MessageUiState

    /** [sessionId]는 카드를 만든 턴의 서버 세션이다 — 그 뒤 세션이 바뀌어도 저장은 이 값을 쓴다. */
    data class DumpCard(
        val id: String,
        val items: List<Task>,
        val checked: Set<String>,
        val sessionId: String,
        val saved: Boolean = false,
        val turnIndex: Int? = null,
    ) : MessageUiState

    data class SplitCard(
        val id: String,
        val parent: Task,
        val sessionId: String,
        val saved: Boolean = false,
        val turnIndex: Int? = null,
    ) : MessageUiState
}

internal fun resultBubble(turnSeq: Int, sessionId: String, turn: ChatTurn): MessageUiState.Ai = MessageUiState.Ai(
    id = "turn#$turnSeq",
    sessionId = sessionId,
    turnIndex = turnSeq,
    text = when (turn) {
        is ChatTurn.Chat -> UiText.Raw(turn.message)
        is ChatTurn.Tasks -> UiText.Raw(turn.message)
        is ChatTurn.Unknown -> uiText(R.string.onboarding_bubble_unknown_turn)
    },
)

/** CREATED만 싣는다 — EDITED는 턴 수신 때 이미 조용히 반영됐다. */
internal fun dumpCard(turn: ChatTurn.Tasks, turnSeq: Int, sessionId: String): MessageUiState.DumpCard? {
    val created = turn.tasks.filter { turn.changes[it.id] == ChangeType.CREATED }
    if (created.isEmpty()) return null
    return MessageUiState.DumpCard(
        id = "dump#$turnSeq",
        items = created.map { it.copy(subtasks = emptyList()) },
        checked = created.map { it.id }.toSet(),
        sessionId = sessionId,
        turnIndex = turnSeq,
    )
}

internal fun splitCard(turn: ChatTurn.Tasks, turnSeq: Int, sessionId: String): MessageUiState.SplitCard? {
    val parent = turn.tasks.firstOrNull { it.subtasks.isNotEmpty() } ?: return null
    return MessageUiState.SplitCard(id = "split#$turnSeq", parent = parent, sessionId = sessionId, turnIndex = turnSeq)
}

internal val MessageUiState.sessionId: String?
    get() = when (this) {
        is MessageUiState.Ai -> sessionId
        is MessageUiState.DumpCard -> sessionId
        is MessageUiState.SplitCard -> sessionId
        else -> null
    }

internal val MessageUiState.turnIndex: Int?
    get() = when (this) {
        is MessageUiState.Ai -> turnIndex
        is MessageUiState.DumpCard -> turnIndex
        is MessageUiState.SplitCard -> turnIndex
        else -> null
    }
