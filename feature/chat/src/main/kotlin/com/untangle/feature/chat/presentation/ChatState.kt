package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract

/**
 * Chat screen state — immutable snapshot the screen renders from (DESIGN-SPEC §3).
 *
 * The visible transcript ([messages]) is **derived** from these primitive fields via
 * [chatScript]; only the primitives live in the constructor so `StateFlow` re-emits on
 * any meaningful change. Chat is a mock — no data layer, no persistence.
 *
 * @param currentFlow active scripted co-planning flow (or [ChatFlow.None] = picker).
 * @param context the item under discussion, shown in the header context card.
 * @param splitAnswered whether the split flow's "가장 막히는 부분" chip was chosen.
 * @param splitAnswer the chosen split answer (rendered as a user bubble); null until answered.
 * @param userDump text typed into the input bar to start a brain dump (mock).
 */
internal data class ChatState(
    val currentFlow: ChatFlow = ChatFlow.None,
    val context: String = DEFAULT_CONTEXT,
    val splitAnswered: Boolean = false,
    val splitAnswer: String? = null,
    val userDump: String? = null,
) : BaseContract.State {

    /** Derived scripted transcript for the current flow. */
    val messages: List<ChatMessage> get() = chatScript(this)
}
