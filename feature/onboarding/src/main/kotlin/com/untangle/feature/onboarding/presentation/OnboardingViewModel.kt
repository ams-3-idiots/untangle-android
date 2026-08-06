package com.untangle.feature.onboarding.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.uiText
import com.untangle.feature.onboarding.R
import com.untangle.feature.onboarding.domain.usecase.GetSuggestedNameUseCase
import com.untangle.feature.onboarding.domain.usecase.SetUserNameUseCase
import com.untangle.feature.onboarding.domain.usecase.SignOutUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
internal class OnboardingViewModel @Inject constructor(
    private val setUserName: SetUserNameUseCase,
    private val getSuggestedName: GetSuggestedNameUseCase,
    private val signOut: SignOutUseCase,
    private val analytics: AnalyticsHelper,
) : BaseViewModel<OnboardingContract.State, OnboardingContract.Intent, OnboardingContract.Event, OnboardingContract.SideEffect>(
    OnboardingContract.State(),
) {

    override fun handleIntent(intent: OnboardingContract.Intent) {
        when (intent) {
            OnboardingContract.Intent.Entered -> {
                viewModelScope.launch {
                    // 프리필은 편의라 실패해도 빈 필드로 진행한다 — 온보딩을 막지 않는다.
                    val suggestion = runCatchingCancellable { getSuggestedName() }.getOrNull()
                    if (!suggestion.isNullOrBlank()) {
                        dispatch(OnboardingContract.Event.SuggestionArrived(suggestion))
                    }
                }
            }

            is OnboardingContract.Intent.NameChanged ->
                dispatch(OnboardingContract.Event.NameEdited(intent.value))

            OnboardingContract.Intent.Confirm -> {
                if (!currentState.canConfirm) return
                dispatch(OnboardingContract.Event.SaveStarted)
                viewModelScope.launch {
                    runCatchingCancellable { setUserName(currentState.name) }
                        .onSuccess {
                            analytics.logEvent(EVENT_ONBOARDING_NAME_SAVED)
                            dispatch(OnboardingContract.Event.Cleared)
                        }
                        .onFailure {
                            dispatch(OnboardingContract.Event.SaveFailed)
                            setSideEffect(
                                OnboardingContract.SideEffect.ShowMessage(
                                    uiText(R.string.onboarding_name_save_failure),
                                ),
                            )
                        }
                }
            }

            OnboardingContract.Intent.SignOut -> {
                if (!currentState.canSignOut) return
                viewModelScope.launch {
                    // 취소 밖에서 — clear가 게이트를 되돌리는 그 순간이 이 화면이 걷히는 순간이다.
                    val cleared = withContext(NonCancellable) {
                        runCatchingCancellable { signOut() }
                    }
                    cleared
                        .onSuccess { dispatch(OnboardingContract.Event.Cleared) }
                        .onFailure {
                            setSideEffect(
                                OnboardingContract.SideEffect.ShowMessage(
                                    uiText(R.string.onboarding_sign_out_failure),
                                ),
                            )
                        }
                }
            }
        }
    }

    override fun reduce(
        state: OnboardingContract.State,
        event: OnboardingContract.Event,
    ): OnboardingContract.State = when (event) {
        is OnboardingContract.Event.NameEdited -> state.copy(name = event.value, hasEdited = true)
        is OnboardingContract.Event.SuggestionArrived ->
            if (state.hasEdited) state else state.copy(name = event.name)

        OnboardingContract.Event.SaveStarted -> state.copy(isSaving = true)
        OnboardingContract.Event.SaveFailed ->
            state.copy(isSaving = false, saveFailures = state.saveFailures + 1)
        OnboardingContract.Event.Cleared -> OnboardingContract.State()
    }
}

private const val EVENT_ONBOARDING_NAME_SAVED = "onboarding_name_saved"
