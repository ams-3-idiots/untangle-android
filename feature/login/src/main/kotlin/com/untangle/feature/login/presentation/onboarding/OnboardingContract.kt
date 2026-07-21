package com.untangle.feature.login.presentation.onboarding

import com.untangle.core.common.base.BaseContract

/**
 * 온보딩 이름 입력 화면의 MVI contract(#129) — State / Intent / reducer Event / 일회성 SideEffect
 * 통합 파일(TEA-246). 저장 성공은 네비게이션 효과가 없다: userName Flow가 반영되는 순간 게이트가
 * 화면을 앱 콘텐츠로 교체한다(로그인 성공과 동일한 "전역 상태만 뒤집는" 관례).
 */
internal interface OnboardingContract {

    data class State(
        val name: String = "",
        val isSaving: Boolean = false,
    ) : BaseContract.State {
        /** trim 후 빈 값이면 [확인] 비활성. 저장 중 중복 탭도 막는다. */
        val canConfirm: Boolean get() = name.isNotBlank() && !isSaving
    }

    sealed interface Intent : BaseContract.Intent {
        data class NameChanged(val value: String) : Intent

        /** [확인] 탭 — trim한 이름을 user prefs에 저장한다. */
        data object Confirm : Intent

        /** 좌상단 뒤로가기 — 로그아웃해 게이트가 로그인 화면으로 복귀한다. */
        data object Back : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data class NameEdited(val value: String) : Event
        data object SaveStarted : Event
        data object SaveFailed : Event

        /**
         * 화면을 떠나는 지점(저장 성공·뒤로가기 로그아웃)에서 초기 [State]로 되돌린다.
         * 게이트가 렌더하는 화면이라 ViewModel이 Activity 스코프로 잔존하므로(#84 선례),
         * 클리어 없이는 로그아웃 후 재온보딩 진입 시 stale `isSaving=true`가 필드를 영구
         * 비활성화한다(#129 버그 수정).
         */
        data object Cleared : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        data class ShowMessage(val message: String) : SideEffect
    }
}
