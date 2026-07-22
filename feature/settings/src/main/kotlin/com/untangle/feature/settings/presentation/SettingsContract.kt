package com.untangle.feature.settings.presentation

import com.untangle.core.common.base.BaseContract

/**
 * MVI contract for the settings screen (#91) — State, Intent, reducer Event and one-shot
 * SideEffect in a single file (project convention). Stays `internal`; only
 * [com.untangle.feature.settings.SettingsRoute] is public.
 */
internal interface SettingsContract {

    /**
     * Immutable snapshot the settings screen renders from. The app version caption is derived
     * from the platform ([android.content.pm.PackageManager]) in the screen, not held here.
     *
     * @param isReportSheetOpen whether the "피드백 보내기" report modal is shown.
     * @param isDeletingAccount whether an account deletion is in flight (#150) — the row goes
     *   inert while it runs so a second tap cannot fire a second `DELETE me`. It is never reset
     *   on success: the session clear tears this screen down.
     */
    data class State(
        val isReportSheetOpen: Boolean = false,
        val isDeletingAccount: Boolean = false,
    ) : BaseContract.State

    /** User inputs for the settings screen. */
    sealed interface Intent : BaseContract.Intent {

        /** Header back button tapped — leave the settings destination. */
        data object Back : Intent

        /** "피드백 보내기" row tapped — open the report modal. */
        data object OpenReportSheet : Intent

        /** Report modal dismissed (swipe / scrim / 취소) without submitting. */
        data object CloseReportSheet : Intent

        /**
         * Report modal submitted. [typeIndex] indexes the label list the sheet rendered
         * (aligned with [com.untangle.feature.settings.domain.model.ReportType] declaration
         * order); [detailText] is the optional free-text detail (`null` when blank).
         */
        data class SubmitFeedback(val typeIndex: Int, val detailText: String?) : Intent

        /** 로그아웃 확인 다이얼로그에서 "로그아웃" 확정 — 공유 세션 스토어를 비워 로그인 게이트로 복귀시킨다. */
        data object Logout : Intent

        /**
         * 계정 삭제 확인 다이얼로그에서 "계정 삭제" 확정 (#150) — 서버 계정을 지우고, 성공 시
         * 로컬 데이터(할 일·세션·이름)를 함께 지운다. 세션이 비워지며 로그인 게이트로 복귀한다.
         */
        data object DeleteAccount : Intent
    }

    /** Reducer events — the only facts [SettingsViewModel.reduce] turns into the next [State]. */
    sealed interface Event : BaseContract.ReducerEvent {

        /** The report modal opened. */
        data object ReportSheetOpened : Event

        /** The report modal closed (dismiss / submit). */
        data object ReportSheetClosed : Event

        /** An account deletion request left for the server (#150) — the row goes inert. */
        data object AccountDeletionStarted : Event

        /**
         * The account deletion failed (#150) — the row becomes tappable again so the user can
         * retry. There is no matching "succeeded" event: on success the session clear returns
         * the app to the login gate and this screen is gone.
         */
        data object AccountDeletionFailed : Event
    }

    /** One-shot effects collected once by the Route. */
    sealed interface SideEffect : BaseContract.SideEffect {

        /** Ask the host to pop this destination (back). */
        data object NavigateBack : SideEffect

        /** One-shot user notice (feedback submit success/failure snackbar). */
        data class ShowMessage(val message: String) : SideEffect
    }
}
