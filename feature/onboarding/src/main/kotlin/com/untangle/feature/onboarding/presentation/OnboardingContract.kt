package com.untangle.feature.onboarding.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText

/** 저장 성공은 네비게이션 효과가 없다 — userName Flow 반영 순간 게이트가 앱 콘텐츠로 교체(전역 상태만 뒤집는 관례). */
internal interface OnboardingContract {

    data class State(
        val name: String = "",
        val isSaving: Boolean = false,
        /** 사용자가 필드를 한 번이라도 건드렸는가 — 뒤늦게 도착한 제안이 입력을 덮지 않게 한다. */
        val hasEdited: Boolean = false,
        /** 연속 저장 실패 횟수 — 성공하면 [Event.Cleared]가 State째 리셋하므로 "연속"이 유지된다. */
        val saveFailures: Int = 0,
    ) : BaseContract.State {
        val canConfirm: Boolean get() = name.isNotBlank() && !isSaving

        /**
         * 저장이 반복 실패하면 로그아웃 탈출구를 연다 — 이 화면의 유일한 출구가 "저장 성공"이고
         * 뒤로가기 어포던스가 없어서, 영구적으로 실패하는 쓰기(prefs 손상)에서는 진행도 이탈도
         * 불가능한 하드 락이 된다.
         */
        val canSignOut: Boolean get() = saveFailures >= SIGN_OUT_ESCAPE_THRESHOLD
    }

    sealed interface Intent : BaseContract.Intent {
        /** 화면 진입 — provider가 남긴 이름 제안을 1회 읽어 프리필한다. */
        data object Entered : Intent

        data class NameChanged(val value: String) : Intent

        data object Confirm : Intent

        /** 반복 실패 탈출구 — [State.canSignOut]일 때만 노출·수용된다. */
        data object SignOut : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {
        data class NameEdited(val value: String) : Event
        data class SuggestionArrived(val name: String) : Event
        data object SaveStarted : Event
        data object SaveFailed : Event

        /**
         * 화면을 떠나는 **모든** 지점에서 초기 [State]로 리셋 — 이탈 경로는 저장 성공과 반복
         * 실패 로그아웃 둘이고, **새 이탈 경로를 추가하면 반드시 함께 dispatch**. 게이트 렌더
         * 화면이라 VM이 Activity 스코프로 잔존하므로, 없으면 재온보딩 때 stale `isSaving=true`가
         * 필드를 영구 비활성화하고 적다 만 이름·소진된 `hasEdited`가 남는다.
         */
        data object Cleared : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {
        /** 해석되지 않은 채 실려 나간다 — 리소스 조회는 Compose를 아는 호스트 소관. */
        data class ShowMessage(val message: UiText) : SideEffect
    }
}

/** 첫 실패는 흔한 일시 실패라 스낵바 재시도 안내만 — 탈출구는 그다음부터 노출된다. */
private const val SIGN_OUT_ESCAPE_THRESHOLD = 2
