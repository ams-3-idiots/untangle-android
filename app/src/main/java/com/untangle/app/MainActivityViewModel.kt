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
import com.untangle.core.datastore.user.UserPreferencesDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 루트가 무엇을 그릴지 — 값을 싣지 않는다([MainActivityViewModel.onboardingChatPending] 참조). */
internal sealed interface MainActivityUiState {
    data object Loading : MainActivityUiState
    data object Login : MainActivityUiState
    data object App : MainActivityUiState
}

/**
 * 로그인 게이트를 피처가 아니라 **컴포지션 루트**가 소유한다 — 무엇을 그릴지 고르는 일은 조립이고,
 * 그 판단에 필요한 두 신호는 어느 한 피처의 것이 아니다.
 */
@HiltViewModel
internal class MainActivityViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    tokenManager: TokenManager,
    userPreferences: UserPreferencesDataSource,
    private val settingsPreferences: SettingsPreferencesDataSource,
    private val analytics: AnalyticsHelper,
    private val sessionRecorder: SessionRecorder,
    private val attributionTracker: AttributionTracker,
    installAttribution: InstallAttribution,
) : ViewModel() {

    private val pendingExternalEntry = PendingExternalEntryState(savedStateHandle)
    val pendingExternalUri: StateFlow<String?> = pendingExternalEntry.uri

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

    /**
     * 두 Flow를 `combine`하므로 전부 첫 방출을 마칠 때까지 [MainActivityUiState.Loading]이다 —
     * 콜드스타트에 prefs 로딩이 늦어 강제 온보딩 챗 시트보다 홈이 먼저 깜빡이는 일이 구조적으로 없다.
     *
     * 두 번째 인자는 **값을 쓰지 않고 방출 시점만 쓴다**(아래 `onboardingChatPending`이 같은
     * 업스트림에서 따로 읽는다). 여기 빼면 App 분기가 그 신호보다 먼저 나가 강제 온보딩 챗이
     * 한 프레임 늦게 뜬다.
     */
    private val _onboardingChatPending = MutableStateFlow(false)

    val uiState: StateFlow<MainActivityUiState> = combine(
        tokenManager.authState,
        userPreferences.onboardingChatDone,
    ) { auth, chatDone ->
        val stage = when (auth) {
            AuthState.Loading -> MainActivityUiState.Loading
            AuthState.Unauthenticated -> MainActivityUiState.Login
            AuthState.Authenticated -> MainActivityUiState.App
        }
        // 같은 방출에서 함께 세운다 — 아래 KDoc의 원자성이 이 한 줄에 걸려 있다.
        _onboardingChatPending.value = stage == MainActivityUiState.App && !chatDone
        stage
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = MainActivityUiState.Loading,
    )

    /**
     * **[uiState]에 싣지 않는 것이 계약이다.** 이 값은 앱을 쓰는 도중 true→false로 뒤집히는데
     * (feature:chat이 시트에 진입하는 순간 플래그를 쓴다), `App`이 그것을 payload로 나르면
     * `AnimatedContent`의 `targetState`가 바뀌어 **화면 전환**으로 읽힌다 — 앱 콘텐츠가 새
     * 컴포지션에서 다시 만들어지고 그 안의 `NavDisplay` 백스택·`Navigator`가 통째로 유실된다.
     *
     * **그런데 [uiState]와 같은 방출에서 세워져야 한다.** 별도 flow로 두고 자기 초기값(`false`)에서
     * 출발시키면, `App`이 처음 그려지는 프레임엔 반드시 false다 — 세션을 막 발급받은 사용자에게
     * dismiss 불가 온보딩 시트가 뜨기 **전에 홈이 한 번 노출**되고, 그 창에서 회고 게이트와 챗
     * 자동 오픈까지 열려 프로세스당 1회 가드가 소진된다. 그래서 위 `combine`이 이 값을 함께 쓴다.
     *
     * **`App`일 때만 true인 것도 계약이다.** 저장된 플래그만 보면 로그아웃이 계정 키를 비우는 순간
     * true로 뒤집히는데, 그때 앱 콘텐츠는 전환 애니메이션 동안 아직 살아 있어 강제 시트가 떴다가
     * 사라진다. 그 시트는 진입만으로 완료 플래그를 다시 쓰므로(feature:chat #152) **로그아웃이 조용히
     * 온보딩을 소진시킨다** — 실기기에서 관측된 버그다.
     */
    val onboardingChatPending: StateFlow<Boolean> = _onboardingChatPending.asStateFlow()

    /**
     * 초기값 `false`가 계약이다 — 저장된 값을 읽기 전에 권한 요청이 튀어나가지 않게 한다.
     * [uiState]의 `combine`에 넣지 않는 것도 계약이다 — 그 `combine`은 게이트 판정 2신호
     * 전용이라 세 번째 신호를 끼우면 첫 방출이 늦어져 스플래시가 길어진다.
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

    fun replacePendingExternalUri(uri: String) {
        pendingExternalEntry.replace(uri)
    }

    fun consumePendingExternalUri(uri: String) {
        pendingExternalEntry.consume(uri)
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
