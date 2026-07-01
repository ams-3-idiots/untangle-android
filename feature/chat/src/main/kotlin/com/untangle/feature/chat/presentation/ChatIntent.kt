package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract

/**
 * User/system inputs for the chat screen. Sample intents only — the real set lands
 * with the product spec. Stays `internal` (vertical slice).
 */
internal sealed interface ChatIntent : BaseContract.Intent {

    /** Screen entered or refresh requested. */
    data object Refresh : ChatIntent

    /** User asked to close the chat sheet (sample one-shot effect). */
    data object CloseClicked : ChatIntent
}
