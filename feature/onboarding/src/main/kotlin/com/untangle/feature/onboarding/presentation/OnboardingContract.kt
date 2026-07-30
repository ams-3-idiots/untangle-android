package com.untangle.feature.onboarding.presentation

import com.untangle.core.common.base.BaseContract

/** 저장 성공은 네비게이션 효과가 없다 — userName Flow 반영 순간 게이트가 앱 콘텐츠로 교체(전역 상태만 뒤집는 관례). */
internal interface OnboardingContract {

    data class State(
        val name: String = "",
        val isSaving: Boolean = false,
        /** 사용자가 필드를 한 번이라도 건드렸는가 — 뒤늦게 도착한 제안이 입력을 덮지 않게 한다. */
        val hasEdited: Boolean = false,
    ) : BaseContract.State {
        val canConfirm: Boolean get() = name.isNotBlank() && !isSaving
    }

    sealed interface Intent : BaseContract.Intent {
        /** 화면 진입 — provider가 남긴 이름 제안을 1회 읽어 프리필한다. */
        data object Entered : Intent

        data class NameChanged(val value: String) : Intent

        data object Confirm : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data class NameEdited(val value: String) : Event
        data class SuggestionArrived(val name: String) : Event
        data object SaveStarted : Event
        data object SaveFailed : Event

        /**
         * 화면을 떠나는 **모든** 지점에서 초기 [State]로 리셋 — 현재 이탈 경로는 저장 성공
         * 하나뿐이고, **새 이탈 경로를 추가하면 반드시 함께 dispatch**. 게이트 렌더 화면이라
         * VM이 Activity 스코프로 잔존하므로, 없으면 재온보딩 때 stale `isSaving=true`가 필드를
         * 영구 비활성화하고 적다 만 이름·소진된 `hasEdited`가 남는다.
         */
        data object Cleared : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        data class ShowMessage(val message: String) : SideEffect
    }
}
