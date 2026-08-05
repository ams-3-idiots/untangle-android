package com.untangle.feature.settings.presentation.privacy

import com.untangle.core.common.base.BaseContract

internal interface PrivacyContract {

    /**
     * [sessionRecordingEnabled]: 저장된 값의 거울일 뿐 사용자 탭으로 직접 뒤집지 않는다 —
     * 스위치가 낙관적으로 움직이면 쓰기 실패 시 화면과 실제 수집 여부가 갈린다. 기본값
     * `true`는 prefs 기본(옵트아웃 모델)과 같아 첫 프레임에 스위치가 튀지 않는다.
     */
    data class State(
        val sessionRecordingEnabled: Boolean = true,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {

        data object Back : Intent

        /** 화면 이용 기록 수집 허용/거부 — 쓰기만 하고 상태는 저장된 값의 방출로 돌아온다. */
        data class SetSessionRecording(val enabled: Boolean) : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        /** 저장된 화면 이용 기록 설정이 도착했다(최초 + 이후 변경). */
        data class SessionRecordingLoaded(val enabled: Boolean) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect
    }
}
