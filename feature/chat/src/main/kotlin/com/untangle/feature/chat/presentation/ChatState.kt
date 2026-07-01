package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract

/**
 * Chat screen state — immutable snapshot the screen renders from.
 *
 * Minimal placeholder: only [isLoading] for now. Real fields land with the
 * product spec. Stays `internal` (vertical slice).
 */
internal data class ChatState(
    val isLoading: Boolean = false,
) : BaseContract.State
