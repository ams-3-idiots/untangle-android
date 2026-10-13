package com.untangle.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.app.attribution.InstallAttribution
import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.replay.api.SessionRecorder
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 루트가 무엇을 그릴지 — 값을 싣지 않는다. `App`이 값을 나르면 그 값이 바뀔 때마다 `AnimatedContent`의
 * `targetState`가 바뀌어 **화면 전환**으로 읽히고, 앱 콘텐츠의 `NavDisplay` 백스택·`Navigator`가 통째로 유실된다.
 */
internal sealed interface MainActivityUiState {
    data object Loading : MainActivityUiState
    data object Login : MainActivityUiState
    data object App : MainActivityUiState
}

/**
 * 로그인 게이트를 피처가 아니라 **컴포지션 루트**가 소유한다 — 무엇을 그릴지 고르는 일은 조립이고,
 * 그 판단에 필요한 신호는 어느 한 피처의 것이 아니다.
 */
@HiltViewModel
internal class MainActivityViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    tokenManager: TokenManager,
    private val settingsPreferences: SettingsPreferencesDataSource,
    private val analytics: AnalyticsHelper,
    private val sessionRecorder: SessionRecorder,
    private val attributionTracker: AttributionTracker,
    installAttribution: InstallAttribution,
) : ViewModel() {

    /** 로그인 게이트를 지나는 최신 딥 링크 하나. */
    val pendingDeepLink: StateFlow<String?> = savedStateHandle.getStateFlow(PENDING_DEEP_LINK, null)

    init {
        // 하이드레이션은 답이 필요한 UI가 생겼을 때 시작한다. 싱글턴 생성자에 걸면 "누가 먼저
        // 주입하느냐"에 시점이 달리고, 아무도 주입하지 않으면 아예 돌지 않는다(멱등).
        tokenManager.start()

        // 계측 신원 배선은 **여기**다 — core:auth는 토큰만 알고 계측 벤더를 모른다. 세션이 바뀌는
        // 모든 경로(로그인·회전·하이드레이션·로그아웃 네 갈래)가 이 한 스트림으로 수렴하므로
        // 경로별 중복 배선이 없다. 이벤트와 리플레이·어트리뷰션에 **같은 값을 같은 시점에** 넣는 지점이기도 하다.
        viewModelScope.launch {
            tokenManager.userId.collect { id ->
                analytics.setUserId(id)
                analytics.setUserProperty(PROP_APP_USER_ID, id)
                sessionRecorder.setUserId(id)
                attributionTracker.setUserId(id)
            }
        }

        // 유입 경로는 설치당 1회, fire-and-forget — 게이트 판정을 기다리게 하지 않는다. 실패·재시도 정책은
        // InstallAttribution이 쥔다. Activity 재생성마다 다시 불리지만 마커가 두 번째부터를 no-op으로 만든다.
        viewModelScope.launch { installAttribution.captureOnce() }
    }

    val uiState: StateFlow<MainActivityUiState> = tokenManager.authState
        .map { auth ->
            when (auth) {
                AuthState.Loading -> MainActivityUiState.Loading
                AuthState.Unauthenticated -> MainActivityUiState.Login
                AuthState.Authenticated -> MainActivityUiState.App
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = MainActivityUiState.Loading,
        )

    /**
     * 초기값 `false`가 계약이다 — 저장된 값을 읽기 전에 권한 요청이 튀어나가지 않게 한다.
     * [uiState]에 prefs 신호를 섞지 않는 것도 계약이다 — 첫 방출이 늦어져 스플래시가 길어진다.
     */
    val notificationPermissionPending: StateFlow<Boolean> = settingsPreferences
        .notificationPermissionRequestCount
        .map { count -> count < MAX_NOTIFICATION_PERMISSION_REQUESTS }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = false,
        )

    fun markNotificationPermissionRequested() {
        viewModelScope.launch { settingsPreferences.incrementNotificationPermissionRequestCount() }
    }

    fun updateNotificationPermission(granted: Boolean?) {
        analytics.setUserProperty(
            "notif_permission",
            when (granted) {
                true -> "granted"
                false -> "denied"
                null -> "n_a"
            },
        )
    }

    fun onNotificationPermissionResult(granted: Boolean) {
        updateNotificationPermission(granted)
        analytics.logEvent(
            "notification_permission_result",
            mapOf("granted" to granted, "source" to "startup"),
        )
    }

    fun replacePendingDeepLink(deepLink: String) {
        savedStateHandle[PENDING_DEEP_LINK] = deepLink
    }

    /** 같은 값일 때만 지운다 — 오래된 소비자가 그사이 들어온 새 딥 링크를 지우지 못하게. */
    fun consumePendingDeepLink(deepLink: String) {
        if (pendingDeepLink.value == deepLink) savedStateHandle[PENDING_DEEP_LINK] = null
    }
}

/**
 * 설정 화면의 리마인더 토글도 같은 값을 쓴다(`feature:settings`) — 진입점을 구분하지 않는 누적
 * 횟수라 한쪽만 바꾸면 결정이 깨진다. Android 13은 두 번 거절하면 OS가 대화상자를 더 띄우지
 * 않으므로 앱이 세는 횟수와 실제로 뜨는 횟수가 어긋나지 않는다.
 */
private const val MAX_NOTIFICATION_PERMISSION_REQUESTS = 2

/**
 * `setUserId`와 같은 값을 user property로 한 번 더 싣는다 — GA4 표준 리포트는 `user_id`를 측정기준
 * 으로 노출하지 않아 이것 없이는 콘솔에서 사용자 단위로 쪼갤 수 없다. 이름이 `user_id`가 **아닌**
 * 이유는 GA4 예약 이름이라 SDK가 거부하기 때문(`AnalyticsParams`는 예약 접두사만 검사한다).
 */
private const val PROP_APP_USER_ID = "app_user_id"

private const val STOP_TIMEOUT_MS = 5_000L

private const val PENDING_DEEP_LINK = "pending_deep_link"
