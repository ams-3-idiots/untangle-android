package com.untangle.feature.onboarding.presentation

import com.untangle.core.common.base.BaseContract

/** 저장 성공은 네비게이션 효과가 없다 — userName Flow 반영 순간 게이트가 앱 콘텐츠로 교체(전역 상태만 뒤집는 관례). */
internal interface OnboardingContract {

    data class State(
        val name: String = "",
        val isSaving: Boolean = false,
    ) : BaseContract.State {
        val canConfirm: Boolean get() = name.isNotBlank() && !isSaving
    }

    sealed interface Intent : BaseContract.Intent {
        data class NameChanged(val value: String) : Intent

        data object Confirm : Intent

        /** 좌상단 뒤로가기 — 로그아웃해 게이트가 로그인 화면으로 복귀한다. */
        data object Back : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data class NameEdited(val value: String) : Event
        data object SaveStarted : Event
        data object SaveFailed : Event

        /**
         * 화면을 떠나는 **모든** 지점에서 초기 [State]로 리셋 — **새 이탈 경로를 추가하면 반드시
         * 함께 dispatch**. 게이트 렌더 화면이라 VM이 Activity 스코프로 잔존하므로, 없으면 재온보딩
         * 때 stale `isSaving=true`가 필드를 영구 비활성화하고 적다 만 이름이 남는다.
         */
        data object Cleared : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        data class ShowMessage(val message: String) : SideEffect
    }
}
