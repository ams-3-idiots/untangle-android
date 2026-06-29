package com.untangle.feature.todo.presentation

import com.untangle.core.common.mvi.UiIntent

/**
 * User/system inputs for the todo screen. Sample intents only — the real set lands
 * with the product spec. Stays `internal` (vertical slice).
 */
internal sealed interface TodoIntent : UiIntent {

    /** Screen entered or refresh requested. */
    data object Refresh : TodoIntent

    /** User asked to open the inbox destination (sample cross-feature navigation). */
    data object OpenInboxClicked : TodoIntent
}
