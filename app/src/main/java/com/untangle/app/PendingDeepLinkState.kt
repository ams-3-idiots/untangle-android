package com.untangle.app

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.StateFlow

/** 로그인 게이트를 지나는 최신 딥 링크 하나를 저장하고, 오래된 소비자가 새 값을 지우지 못하게 한다. */
internal class PendingDeepLinkState(
    private val savedStateHandle: SavedStateHandle,
) {
    val deepLink: StateFlow<String?> = savedStateHandle.getStateFlow(PENDING_DEEP_LINK, null)

    fun replace(deepLink: String) {
        savedStateHandle[PENDING_DEEP_LINK] = deepLink
    }

    fun consume(deepLink: String) {
        if (this.deepLink.value == deepLink) savedStateHandle[PENDING_DEEP_LINK] = null
    }
}

private const val PENDING_DEEP_LINK = "pending_deep_link"
