package com.untangle.feature.inbox.presentation

import com.untangle.core.common.base.BaseContract

/**
 * User/system inputs for the inbox screen. Sample intents only — the real set
 * lands with the product spec. Stays `internal` (vertical slice).
 */
internal sealed interface InboxIntent : BaseContract.Intent {

    /** Screen entered or pull-to-refresh requested. */
    data object Refresh : InboxIntent

    /** User asked to open the chat destination (sample cross-feature navigation). */
    data object OpenChatClicked : InboxIntent
}
