package com.untangle.feature.todo.presentation

import com.untangle.core.common.base.BaseContract

/**
 * User/system inputs for the todo (home) screen. Sample intents only — the real set
 * lands with the product spec. Stays `internal` (vertical slice).
 */
internal sealed interface TodoIntent : BaseContract.Intent {

    /** Screen entered or refresh requested. */
    data object Refresh : TodoIntent

    /** User asked to open the inbox (archive) destination — pushes onto the back stack. */
    data object OpenInboxClicked : TodoIntent

    /** User asked to open AI chat — opens the app-owned overlay sheet. */
    data object OpenChatClicked : TodoIntent
}
