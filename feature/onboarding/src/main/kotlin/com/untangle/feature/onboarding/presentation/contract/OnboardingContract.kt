package com.untangle.feature.onboarding.presentation.contract

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.onboarding.domain.model.ChatTurn
import com.untangle.feature.onboarding.presentation.contract.constants.Done
import com.untangle.feature.onboarding.presentation.contract.constants.OnboardingPick
import com.untangle.feature.onboarding.presentation.contract.state.MessageUiState
import com.untangle.feature.onboarding.presentation.contract.state.ReportTargetUiState

internal interface OnboardingContract {

    data class State(
        val history: List<MessageUiState>,
        val serverSessionId: String? = null,
        val turnSeq: Int = 0,
        val loading: Boolean = false,
        /** 재시도를 소진한 턴 — 턴 스코프라 다음 전송이 끈다(켜진 채면 나가는 문이 대화 중간에 남는다). */
        val stuck: Boolean = false,
        val options: List<String> = emptyList(),
        val thumbsUpIds: Set<String> = emptySet(),
        val reportedIds: Set<String> = emptySet(),
        val reportTarget: ReportTargetUiState? = null,
    ) : BaseContract.State {

        val messages: List<MessageUiState>
            get() = buildList {
                addAll(history)
                if (loading) add(MessageUiState.Typing)
                if (homeCtaVisible) add(MessageUiState.HomeCta)
            }

        val picksVisible: Boolean get() = !loading && history.none { it is MessageUiState.User }

        val done: Boolean get() = history.any { it is MessageUiState.Ai && it.id == Done.id }

        /**
         * 둘을 한 불리언으로 합치지 않는다 — 합치면 AI 실패가 입력까지 잠가, 아무것도 저장하지 못한 사용자가
         * 빈손으로 홈에 밀려난다. 다시 적어 보는 것이 실패 뒤의 유일한 회복 수단이다.
         */
        val homeCtaVisible: Boolean get() = done || stuck

        val inputEnabled: Boolean get() = !done
    }

    sealed interface Intent : BaseContract.Intent {

        data class SendTurn(val text: String) : Intent

        data class Pick(val pick: OnboardingPick) : Intent

        data class ToggleDumpItem(val cardId: String, val taskId: String) : Intent

        data class SaveDumpCard(val cardId: String) : Intent

        data class SaveSplitCard(val cardId: String) : Intent

        data object GoHome : Intent

        data class ThumbsUp(val target: ReportTargetUiState) : Intent

        data class ReportMessage(val target: ReportTargetUiState) : Intent

        data class SubmitReport(val typeIndex: Int, val detailText: String?) : Intent

        data object DismissReport : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class TurnSent(val text: String) : Event

        data class TurnReceived(val turnSeq: Int, val sessionId: String, val turn: ChatTurn) : Event

        data object TurnFailed : Event

        data class DumpItemToggled(val cardId: String, val taskId: String) : Event

        data class CardSaved(val cardId: String) : Event

        data class ThumbsUpToggled(val id: String) : Event

        data class ReportOpened(val target: ReportTargetUiState) : Event

        data object ReportClosed : Event

        data class ReportSubmitted(val id: String) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data class ShowMessage(val message: UiText) : SideEffect

        data object NavigateHome : SideEffect
    }
}
