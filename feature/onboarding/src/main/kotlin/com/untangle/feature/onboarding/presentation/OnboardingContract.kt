package com.untangle.feature.onboarding.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText

/** 저장 성공에 네비게이션 효과가 없는 이유 — userName Flow가 반영되는 순간 게이트가 화면을 교체한다. */
internal interface OnboardingContract {

    data class State(
        val name: String = "",
        val isSaving: Boolean = false,
        /** 뒤늦게 도착한 제안이 쓰고 있던 입력을 덮지 않게 한다. */
        val hasEdited: Boolean = false,
        val saveFailures: Int = 0,
    ) : BaseContract.State {
        val canConfirm: Boolean get() = name.isNotBlank() && !isSaving

        /**
         * 이 화면의 유일한 출구가 "저장 성공"이고 뒤로가기 어포던스가 없어서, 영구적으로 실패하는
         * 쓰기(prefs 손상)에서는 진행도 이탈도 불가능한 하드 락이 된다 — 그 탈출구. 세션은 건드리지
         * 않는다: 게스트 세션 발급이 멱등하지 않아 세션을 비우면 재실행마다 새 계정이 생긴다.
         */
        val canExit: Boolean get() = saveFailures >= EXIT_ESCAPE_THRESHOLD
    }

    sealed interface Intent : BaseContract.Intent {
        data object Entered : Intent

        data class NameChanged(val value: String) : Intent

        data object Confirm : Intent

        data object Exit : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data class NameEdited(val value: String) : Event
        data class SuggestionArrived(val name: String) : Event
        data object SaveStarted : Event
        data object SaveFailed : Event

        /**
         * 화면을 떠나는 **모든** 지점에서 dispatch — 새 이탈 경로를 추가하면 반드시 함께. 게이트
         * 렌더 화면이라 VM이 Activity 스코프로 잔존해, 없으면 재온보딩 때 stale `isSaving=true`가
         * 필드를 영구 비활성화하고 적다 만 이름·소진된 `hasEdited`가 남는다.
         */
        data object Cleared : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        /** 해석되지 않은 채 실려 나간다 — 리소스 조회는 Compose를 아는 호스트 소관. */
        data class ShowMessage(val message: UiText) : SideEffect

        /** feature ↛ app이라 Activity를 직접 참조할 수 없다 — 종료는 호스트(Route) 소관. */
        data object ExitApp : SideEffect
    }
}

private const val EXIT_ESCAPE_THRESHOLD = 2
