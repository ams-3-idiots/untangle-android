package com.untangle.app

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.StateFlow

/** 로그인 게이트를 지나는 최신 외부 진입 URI 하나를 저장하고, 오래된 소비자가 새 값을 지우지 못하게 한다. */
internal class PendingExternalEntryState(
    private val savedStateHandle: SavedStateHandle,
) {
    val uri: StateFlow<String?> = savedStateHandle.getStateFlow(PENDING_EXTERNAL_URI, null)

    fun replace(uri: String) {
        savedStateHandle[PENDING_EXTERNAL_URI] = uri
    }

    fun consume(uri: String) {
        if (this.uri.value == uri) savedStateHandle[PENDING_EXTERNAL_URI] = null
    }
}

private const val PENDING_EXTERNAL_URI = "pending_external_uri"
