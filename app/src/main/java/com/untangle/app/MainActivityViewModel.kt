package com.untangle.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.app.attribution.InstallAttribution
import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.replay.api.SessionRecorder
import com.untangle.core.auth.TokenManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class MainActivityViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    tokenManager: TokenManager,
    private val analytics: AnalyticsHelper,
    private val sessionRecorder: SessionRecorder,
    private val attributionTracker: AttributionTracker,
    installAttribution: InstallAttribution,
) : ViewModel() {

    val pendingDeepLink: StateFlow<String?> = savedStateHandle.getStateFlow(PENDING_DEEP_LINK, null)
    val authState = tokenManager.authState

    init {
        tokenManager.start()

        viewModelScope.launch {
            tokenManager.userId.collect { id ->
                analytics.setUserId(id)
                analytics.setUserProperty(PROP_APP_USER_ID, id)
                sessionRecorder.setUserId(id)
                attributionTracker.setUserId(id)
            }
        }

        viewModelScope.launch { installAttribution.captureOnce() }
    }

    fun replacePendingDeepLink(deepLink: String) {
        savedStateHandle[PENDING_DEEP_LINK] = deepLink
    }

    fun consumePendingDeepLink(deepLink: String) {
        if (pendingDeepLink.value == deepLink) savedStateHandle[PENDING_DEEP_LINK] = null
    }
}

/**
 * `setUserId`와 같은 값을 user property로 한 번 더 싣는다 — GA4 표준 리포트는 `user_id`를 측정기준
 * 으로 노출하지 않아 이것 없이는 콘솔에서 사용자 단위로 쪼갤 수 없다. 이름이 `user_id`가 **아닌**
 * 이유는 GA4 예약 이름이라 SDK가 거부하기 때문(`AnalyticsParams`는 예약 접두사만 검사한다).
 */
private const val PROP_APP_USER_ID = "app_user_id"

private const val PENDING_DEEP_LINK = "pending_deep_link"
