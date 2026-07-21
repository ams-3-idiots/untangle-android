package com.untangle.feature.onboarding.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.feature.onboarding.domain.usecase.SetUserNameUseCase
import com.untangle.feature.onboarding.domain.usecase.SignOutUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 온보딩 이름 입력 화면의 MVI ViewModel(#129). [OnboardingContract.Intent.Confirm]에서 이름을
 * 저장하면 게이트가 userName Flow로 감지해 앱으로 교체한다 — 실패만 스낵바로 알리고 재시도
 * 가능 상태로 되돌린다. 뒤로가기는 로그아웃([SignOutUseCase] — 게이트가 로그인 화면 복귀).
 *
 * 게이트가 렌더하는 화면이라 이 VM은 Activity 스코프로 잔존한다(#84 선례) — 화면을 떠나는
 * 모든 지점(저장 성공·로그아웃)에서 [OnboardingContract.Event.Cleared]로 초기화해 재온보딩
 * 진입 시 stale 상태(비활성 필드·이전 이름)가 노출되지 않게 한다.
 */
@HiltViewModel
internal class OnboardingViewModel @Inject constructor(
    private val setUserName: SetUserNameUseCase,
    private val signOut: SignOutUseCase,
) : BaseViewModel<OnboardingContract.State, OnboardingContract.Intent, OnboardingContract.Event, OnboardingContract.SideEffect>(
    OnboardingContract.State(),
) {

    override fun handleIntent(intent: OnboardingContract.Intent) {
        when (intent) {
            is OnboardingContract.Intent.NameChanged ->
                dispatch(OnboardingContract.Event.NameEdited(intent.value))

            OnboardingContract.Intent.Confirm -> {
                if (!currentState.canConfirm) return
                dispatch(OnboardingContract.Event.SaveStarted)
                viewModelScope.launch {
                    // 성공 시 초기 상태로 클리어 — 빈 이름이라 canConfirm=false가 재탭을 계속 막고,
                    // Activity 스코프로 잔존하는 이 VM이 재온보딩 때 stale 상태(비활성 필드·이전
                    // 이름)를 노출하지 않는다(#129 버그 수정).
                    runCatching { setUserName(currentState.name) }
                        .onSuccess { dispatch(OnboardingContract.Event.Cleared) }
                        .onFailure {
                            dispatch(OnboardingContract.Event.SaveFailed)
                            setSideEffect(
                                OnboardingContract.SideEffect.ShowMessage("이름 저장에 실패했어요. 다시 시도해주세요"),
                            )
                        }
                }
            }

            OnboardingContract.Intent.Back -> {
                // 로그아웃 이탈도 클리어 — 다른 계정 재로그인 시 이전에 적다 만 이름이 남지 않게.
                dispatch(OnboardingContract.Event.Cleared)
                viewModelScope.launch { signOut() }
            }
        }
    }

    override fun reduce(
        state: OnboardingContract.State,
        event: OnboardingContract.Event,
    ): OnboardingContract.State = when (event) {
        is OnboardingContract.Event.NameEdited -> state.copy(name = event.value)
        OnboardingContract.Event.SaveStarted -> state.copy(isSaving = true)
        OnboardingContract.Event.SaveFailed -> state.copy(isSaving = false)
        OnboardingContract.Event.Cleared -> OnboardingContract.State()
    }
}
