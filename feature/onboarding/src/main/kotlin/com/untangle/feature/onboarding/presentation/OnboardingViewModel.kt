package com.untangle.feature.onboarding.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.feature.onboarding.domain.usecase.SetUserNameUseCase
import com.untangle.feature.onboarding.domain.usecase.SignOutUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 저장 성공은 전역 상태만 뒤집고(게이트가 교체) 실패만 스낵바. 화면을 떠나는 모든 지점에서
 * [OnboardingContract.Event.Cleared] dispatch(Activity 스코프 잔존 — Cleared KDoc 참조).
 */
@HiltViewModel
internal class OnboardingViewModel @Inject constructor(
    private val setUserName: SetUserNameUseCase,
    private val signOut: SignOutUseCase,
    private val analytics: AnalyticsHelper,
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
                    // 성공 시 클리어 — 빈 이름이라 canConfirm=false가 재탭을 막고, 재온보딩 때
                    // stale 상태가 노출되지 않는다.
                    runCatching { setUserName(currentState.name) }
                        .onSuccess {
                            // 저장이 곧 온보딩 이름 스텝 통과 — 실패 후 재시도는 성공한 번만 센다.
                            analytics.logEvent(EVENT_ONBOARDING_NAME_SAVED)
                            dispatch(OnboardingContract.Event.Cleared)
                        }
                        .onFailure {
                            dispatch(OnboardingContract.Event.SaveFailed)
                            setSideEffect(
                                OnboardingContract.SideEffect.ShowMessage("이름 저장에 실패했어요. 다시 시도해주세요"),
                            )
                        }
                }
            }

            OnboardingContract.Intent.Back -> {
                // 로그아웃 이탈도 클리어 — 다른 계정 재로그인 시 적다 만 이름이 남지 않게.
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

private const val EVENT_ONBOARDING_NAME_SAVED = "onboarding_name_saved"
