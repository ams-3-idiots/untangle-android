package com.untangle.feature.settings.presentation.privacy

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 개인정보 처리 MVI ViewModel. 이 화면이 쥔 상태는 화면 이용 기록 스위치 하나이며, 그 값의
 * 출처는 저장소뿐이다 — 인텐트는 쓰기만 하고 상태는 구독으로 돌아온다. 계약 정본:
 * feature/settings/CLAUDE.md.
 */
@HiltViewModel
internal class PrivacyViewModel @Inject constructor(
    private val settingsPreferences: SettingsPreferencesDataSource,
) : BaseViewModel<PrivacyContract.State, PrivacyContract.Intent, PrivacyContract.Event, PrivacyContract.SideEffect>(
    PrivacyContract.State(),
) {

    init {
        // 스위치는 저장된 값만 비춘다 — 쓰기가 실패해도 화면이 실제 수집 여부와 갈리지 않는다.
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
                    // 기록 seam은 이 값을 관찰한다 — 여기서 recorder를 직접 부르면 쓰기와
                    // 적용이 두 경로가 되고, 재실행 시 읽는 값과 갈릴 수 있다.
                    // 쓰기 실패는 스위치가 저장된 값 그대로 머무는 것으로 드러난다(크래시 아님).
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
