package com.untangle.feature.settings.presentation.privacy

import com.untangle.core.common.base.BaseContract

internal interface PrivacyContract {

    /**
     * [sessionRecordingEnabled]는 저장된 값의 거울일 뿐 탭으로 직접 뒤집지 않는다 — 낙관적으로
     * 움직이면 쓰기 실패 시 화면과 실제 수집 여부가 갈린다. 기본값은 prefs 기본(옵트아웃)과 같다.
     */
    data class State(
        val sessionRecordingEnabled: Boolean = true,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {

        data object Back : Intent

        data class SetSessionRecording(val enabled: Boolean) : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class SessionRecordingLoaded(val enabled: Boolean) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect
    }
}
