package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract

/**
 * One-shot effects for the chat screen. Collected once by [com.untangle.feature.chat.ChatSheet].
 * Chat is a navigation leaf — it carries **no** NavKey and never references another
 * feature; its only outward effect is asking the host to dismiss the sheet. Stays
 * `internal` (vertical slice).
 */
internal sealed interface ChatSideEffect : BaseContract.SideEffect {

    /** Ask the host (app-owned sheet) to dismiss the chat sheet. */
    data object Dismiss : ChatSideEffect
}
