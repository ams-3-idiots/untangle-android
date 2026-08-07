package com.untangle.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.datastore.user.UserPreferencesDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** 루트가 무엇을 그릴지 — 값을 싣지 않는다([MainActivityViewModel.onboardingChatPending] 참조). */
internal sealed interface MainActivityUiState {
    data object Loading : MainActivityUiState
    data object Login : MainActivityUiState
    data object Onboarding : MainActivityUiState
    data object App : MainActivityUiState
}

/**
 * 로그인 게이트를 피처가 아니라 **컴포지션 루트**가 소유한다 — 무엇을 그릴지 고르는 일은 조립이고,
 * 그 판단에 필요한 세 신호는 어느 한 피처의 것이 아니다.
 */
@HiltViewModel
internal class MainActivityViewModel @Inject constructor(
    tokenManager: TokenManager,
    userPreferences: UserPreferencesDataSource,
) : ViewModel() {

    init {
        // 하이드레이션은 답이 필요한 UI가 생겼을 때 시작한다. 싱글턴 생성자에 걸면 "누가 먼저
        // 주입하느냐"에 시점이 달리고, 아무도 주입하지 않으면 아예 돌지 않는다(멱등).
        tokenManager.start()
    }

    /**
     * 세 Flow를 `combine`하므로 전부 첫 방출을 마칠 때까지 [MainActivityUiState.Loading]이다 —
     * 콜드스타트에 prefs 로딩이 늦어 온보딩 화면이 깜빡이는 플리커가 구조적으로 없다.
     *
     * 세 번째 인자는 **값을 쓰지 않고 방출 시점만 쓴다**(아래 `onboardingChatPending`이 같은
     * 업스트림에서 따로 읽는다). 여기 빼면 App 분기가 그 신호보다 먼저 나가 강제 온보딩 챗이
     * 한 프레임 늦게 뜬다.
     */
    val uiState: StateFlow<MainActivityUiState> = combine(
        tokenManager.authState,
        userPreferences.userName,
        userPreferences.onboardingChatDone,
    ) { auth, userName, _ ->
        when (auth) {
            AuthState.Loading -> MainActivityUiState.Loading
            AuthState.Unauthenticated -> MainActivityUiState.Login
            AuthState.Authenticated ->
                if (userName == null) MainActivityUiState.Onboarding else MainActivityUiState.App
        }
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
     * 초기값이 `false`인 것도 계약이다: app의 시트 래치는 true에 걸려 **한 번 잠기면 풀리지
     * 않으므로**, 이미 온보딩을 마친 사용자가 한 프레임이라도 true를 보면 닫을 수 없는 시트에 갇힌다.
     */
    val onboardingChatPending: StateFlow<Boolean> = userPreferences.onboardingChatDone
        .map { done -> !done }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = false,
        )
}

private const val STOP_TIMEOUT_MS = 5_000L
