package com.untangle.feature.chat.presentation.contract

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.presentation.activeSegment
import com.untangle.feature.chat.presentation.contract.constants.DumpIntros
import com.untangle.feature.chat.presentation.contract.constants.Greeting
import com.untangle.feature.chat.presentation.contract.constants.SplitIntro
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.ReportTargetUiState
import com.untangle.feature.chat.presentation.contract.state.SessionHistoryUiState
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState

internal interface ChatContract {

    data class State(
        val sessionHistory: SessionHistoryUiState = SessionHistoryUiState(),
        val splitTargets: List<TaskUiState> = emptyList(),
        val loading: Boolean = false,
        /** 마지막 턴이 준 선택지. */
        val options: List<String> = emptyList(),
        val restartDialogVisible: Boolean = false,
        val thumbsUpIds: Set<String> = emptySet(),
        val reportedIds: Set<String> = emptySet(),
        val reportTarget: ReportTargetUiState? = null,
        /** 입력창 글 — 음성 인식 결과를 이어 붙이려고 입력바와 함께 쥔다. */
        val draft: String = "",
        val voiceAvailable: Boolean = false,
        val listening: Boolean = false,
    ) : BaseContract.State {

        val messages: List<MessageUiState> get() = sessionHistory.history + activeSegment(this)

        /** 되돌리기 아이콘 노출 — 이번 대화에 되돌릴 사용자 발화가 있을 때만. */
        val undoVisible: Boolean get() = sessionHistory.history.any { it is MessageUiState.User }

        /**
         * 인사 아래 진입 칩([쏟아내기]·[쪼개기]) — 인사가 남아 있고 사용자 발화가 아직 없을 때만. 칩을 고르면
         * 인사가 안내 문구로 바뀌어 칩도 함께 내려간다.
         */
        val entryChips: Boolean
            get() = sessionHistory.history.none { it is MessageUiState.User } &&
                sessionHistory.history.any { it is MessageUiState.Ai && it.id == Greeting.id }

        /** [쪼개기] 칩은 쪼갤 것이 있을 때만 — 오늘 활성이 0개면 고를 대상이 없다. */
        val splitChipVisible: Boolean get() = entryChips && splitTargets.isNotEmpty()

        /** 쪼개기 후보 pill 노출 — [쏟아내기] 플레이스홀더와 같은 전사 꼬리 판정, Room에 저장돼 프로세스 데스 뒤에도 복원된다. */
        val splitPickVisible: Boolean get() = !loading && splitTargets.isNotEmpty() && splitIntroAtTail

        val splitIntroAtTail: Boolean
            get() = sessionHistory.history.lastOrNull { it is MessageUiState.Ai || it is MessageUiState.User }
                .let { it is MessageUiState.Ai && it.id == SplitIntro.id }
    }

    sealed interface Intent : BaseContract.Intent {

        data object Enter : Intent

        /** [targetId]는 쪼갤 할 일이다 — 전송 목록 상한 밖이어도 요청에 실린다. */
        data class SendTurn(val text: String, val targetId: String? = null) : Intent

        data class ThumbsUp(val target: ReportTargetUiState) : Intent

        data class ReportMessage(val target: ReportTargetUiState) : Intent

        data class SubmitReport(val typeIndex: Int, val detailText: String?) : Intent

        data object DismissReport : Intent

        /** [쏟아내기] 칩. [introIndex]는 안내 3종 중 뽑힌 자리 — 기본값이 뽑는다. */
        data class TapDumpChip(val introIndex: Int = DumpIntros.indices.random()) : Intent

        data object TapSplitChip : Intent

        /** 수정 시트 [쪼개기] 진입 — 제목을 읽어 `{제목} 쪼개줘` 턴을 보낸다. */
        data class EnterSplitTarget(val itemId: String) : Intent

        data object EnterSplitIntro : Intent

        data class ToggleDumpItem(val cardId: String, val taskId: String) : Intent

        data class SaveDumpCard(val cardId: String) : Intent

        data class SplitMore(val cardId: String) : Intent

        /** 「할 일 수정」 시트가 확정한 값 — 저장 전 카드의 초안만 바꾼다(할 일 목록·서버에는 쓰지 않는다). */
        data class EditSplitCard(
            val cardId: String,
            val parent: TaskUiState,
            val subtasks: List<SubtaskUiState>,
        ) : Intent

        data class SaveSplitCard(val cardId: String) : Intent

        /** 저장 안내 칩 — [plannedFor]가 null이면 할 일 탭, 있으면 그 날짜의 계획 탭이다. */
        data class OpenPlacement(val plannedFor: String?) : Intent

        data object LoadMore : Intent

        data object RequestRestart : Intent

        data object DismissRestart : Intent

        data object ConfirmRestart : Intent

        data class ChangeDraft(val text: String) : Intent

        /** 듣는 중이면 듣기를 끝내 그때까지의 결과를 넣는다. 아니면 권한이 있을 때 듣기 시작, 없으면 권한 요청. */
        data class TapMic(val permissionGranted: Boolean) : Intent

        data class MicPermissionResult(val granted: Boolean) : Intent

        /** 시트 닫힘·백그라운드·회전 — 결과를 넣지 않고 입력창도 그대로다. */
        data object CancelVoice : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class ConversationLoaded(val window: SessionHistoryWindow) : Event

        data object ConversationCleared : Event

        data class EntryResolved(val targets: List<TaskUiState>) : Event

        data object TurnSent : Event

        data class TurnReceived(val turn: ChatTurn) : Event

        data object TurnFailed : Event

        data class ThumbsUpToggled(val id: String) : Event

        data class ReportOpened(val target: ReportTargetUiState) : Event

        data object ReportClosed : Event

        data class ReportSubmitted(val id: String) : Event

        data class RestartRequested(val visible: Boolean) : Event

        data object RestartConfirmed : Event

        data class DraftChanged(val text: String) : Event

        data class ListeningChanged(val listening: Boolean) : Event
    }

    /** 스낵바 효과는 시트를 유지한다(저장 = 대화 지속). [NavigateToPlanDay]·[NavigateToTodo]만 시트를 닫고 그 탭으로 간다. */
    sealed interface SideEffect : BaseContract.SideEffect {

        data class ReportDone(val message: UiText) : SideEffect

        data class ShowMessage(val message: UiText) : SideEffect

        data class NavigateToPlanDay(val date: String) : SideEffect

        data object NavigateToTodo : SideEffect

        data object RequestMicPermission : SideEffect

        /** "설정" 액션이 붙은 스낵바 — 거부와 '다시 묻지 않음'을 가르지 않는다. */
        data object MicPermissionDenied : SideEffect
    }
}
