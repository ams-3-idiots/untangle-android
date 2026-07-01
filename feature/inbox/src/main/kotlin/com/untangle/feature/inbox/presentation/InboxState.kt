package com.untangle.feature.inbox.presentation

import com.untangle.core.common.base.BaseContract

/**
 * Inbox screen state — immutable snapshot the screen renders from.
 *
 * Minimal placeholder: only [isLoading] for now. Real fields land with the
 * product spec. Stays `internal` (vertical slice).
 */
internal data class InboxState(
    val isLoading: Boolean = false,
) : BaseContract.State
