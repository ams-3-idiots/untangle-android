package com.untangle.feature.settings.presentation.privacy

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class PrivacyViewModel @Inject constructor(
    private val settingsPreferences: SettingsPreferencesDataSource,
) : BaseViewModel<PrivacyContract.State, PrivacyContract.Intent, PrivacyContract.Event, PrivacyContract.SideEffect>(
    PrivacyContract.State(),
) {

    init {
        viewModelScope.launch {
            settingsPreferences.sessionRecordingEnabled.collect { enabled ->
                dispatch(PrivacyContract.Event.SessionRecordingLoaded(enabled))
            }
        }
    }

    override fun handleIntent(intent: PrivacyContract.Intent) {
        when (intent) {
            PrivacyContract.Intent.Back ->
                setSideEffect(PrivacyContract.SideEffect.NavigateBack)

            is PrivacyContract.Intent.SetSessionRecording ->
                viewModelScope.launch {
                    // 기록 seam이 이 값을 관찰한다 — 여기서 recorder를 직접 부르면 쓰기와 적용이
                    // 두 경로가 되고, 재실행 시 읽는 값과 갈릴 수 있다.
                    runCatchingCancellable { settingsPreferences.setSessionRecordingEnabled(intent.enabled) }
                        .onFailure { Log.w(TAG, "session recording preference write failed", it) }
                }
        }
    }

    override fun reduce(state: PrivacyContract.State, event: PrivacyContract.Event): PrivacyContract.State =
        when (event) {
            is PrivacyContract.Event.SessionRecordingLoaded ->
                state.copy(sessionRecordingEnabled = event.enabled)
        }

    private companion object {
        const val TAG = "UntangleSettings"
    }
}
