package com.untangle.feature.chat.presentation

import com.untangle.core.common.mvi.UiIntent

/**
 * User/system inputs for the chat screen. Sample intents only — the real set lands
 * with the product spec. Stays `internal` (vertical slice).
 */
internal sealed interface ChatIntent : UiIntent {

    /** Screen entered or refresh requested. */
    data object Refresh : ChatIntent

    /** User asked to open the todo destination (sample cross-feature navigation). */
    data object OpenTodoClicked : ChatIntent
}
