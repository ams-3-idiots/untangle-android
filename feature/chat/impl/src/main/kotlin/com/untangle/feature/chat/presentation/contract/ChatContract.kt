package com.untangle.feature.chat.presentation.contract

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.chat.ChatChip
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.presentation.activeSegment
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
        val voiceAvailable: Boolean = false,
        /** null이 아니면 입력바 대신 녹음 바를 보인다. */
        val voiceBar: VoiceBarUiState? = null,
        /** 입력바 칩이 가리키는 할 일, 넘겨받은 순서대로. 제목을 찾지 못한 id는 칩이 되지 않는다([inputChipIds]). */
        val taskChipIds: List<String> = emptyList(),
        /** 입력바 칩과 보낸 말풍선 토큰이 가리키는 할 일의 지금 제목. 값이 null이면 지워진 할 일, 키가 없으면 아직 읽기 전이다. */
        val taskTitles: Map<String, String?> = emptyMap(),
        /** 탱글이 지금 하는 일(진행 상황 조회의 `label`) — 대기 말풍선 옆에 그대로 보인다. */
        val progressLabel: String? = null,
    ) : BaseContract.State {

        val inputChipIds: List<String> get() = taskChipIds.filter { taskTitles[it] != null }

        val inputChipTitles: List<String> get() = taskChipIds.mapNotNull { taskTitles[it] }

        val messages: List<MessageUiState> get() = sessionHistory.history + activeSegment(this)

        /** 되돌리기 아이콘 노출 — 이번 대화에 되돌릴 사용자 발화가 있을 때만. */
        val undoVisible: Boolean get() = sessionHistory.history.any { it is MessageUiState.User }

        val emptyConversation: Boolean
            get() = sessionHistory.conversationId != null && sessionHistory.empty && !loading

        /** 쪼개기 후보 pill 노출 — [쏟아내기] 플레이스홀더와 같은 전사 꼬리 판정, Room에 저장돼 프로세스 데스 뒤에도 복원된다. */
        val splitPickVisible: Boolean get() = !loading && splitTargets.isNotEmpty() && splitIntroAtTail

        val splitIntroAtTail: Boolean
            get() = sessionHistory.history.lastOrNull { it is MessageUiState.Ai || it is MessageUiState.User }
                .let { it is MessageUiState.Ai && it.id == SplitIntro.id }
    }

    sealed interface Intent : BaseContract.Intent {

        /**
         * [taskIds]는 글 앞에 토큰으로 붙일 입력바 칩이고, [targetId]는 쪼갤 할 일이다 — 둘 다 전송 목록 상한
         * 밖이어도 요청에 실린다.
         */
        data class SendTurn(
            val text: String,
            val taskIds: List<String> = emptyList(),
            val targetId: String? = null,
        ) : Intent

        data class RemoveChip(val taskId: String) : Intent

        data class ThumbsUp(val target: ReportTargetUiState) : Intent

        data class ReportMessage(val target: ReportTargetUiState) : Intent

        data class SubmitReport(val typeIndex: Int, val detailText: String?) : Intent

        data object DismissReport : Intent

        // 빈 대화의 네모 칩 — 칩마다 정해진 질문을 첫 턴으로 보낸다.
        data class TapChip(val chip: ChatChip) : Intent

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

        /* ===== 새 탱글 카드 ===== */

        data class AcceptProposal(val cardId: String) : Intent

        data class RejectProposal(val cardId: String) : Intent

        /** 질문 카드에서 선택지를 고른다 — 보내기 전까지 바꿀 수 있다. */
        data class SelectQuestionOption(val cardId: String, val questionId: String, val optionId: String) : Intent

        data class AnswerQuestionText(val cardId: String, val questionId: String, val text: String) : Intent

        data class SkipQuestion(val cardId: String, val questionId: String) : Intent

        data class ShowQuestion(val cardId: String, val index: Int) : Intent

        /** 모든 질문에 답한 묶음을 한 번에 보낸다. */
        data class SubmitAnswers(val cardId: String) : Intent

        data object RequestRestart : Intent

        data object DismissRestart : Intent

        data object ConfirmRestart : Intent

        /** 권한이 있으면 듣기 시작, 없으면 권한 요청. */
        data class TapMic(val permissionGranted: Boolean) : Intent

        data class MicPermissionResult(val granted: Boolean) : Intent

        /** 녹음 바의 보내기 — 듣기를 끝내고 인식한 글을 입력창을 거치지 않고 보낸다. */
        data object SendVoice : Intent

        /** 녹음 바의 휴지통. */
        data object DiscardVoice : Intent

        /** 탭 떠남·백그라운드·회전 — 아무것도 보내지 않는다. */
        data object CancelVoice : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class ConversationLoaded(val window: SessionHistoryWindow) : Event

        data object ConversationCleared : Event

        data class EntryResolved(val targets: List<TaskUiState>) : Event

        data class TurnSent(val clearsChips: Boolean) : Event

        data class TaskTitlesLoaded(val titles: Map<String, String?>) : Event

        data class TurnReceived(val turn: ChatTurn) : Event

        data object TurnFailed : Event

        /** 탱글 턴이 착지했다 — 결과는 전사 행으로 온다. */
        data object TangleTurnLanded : Event

        data class ProgressChanged(val label: String?) : Event

        data class ThumbsUpToggled(val id: String) : Event

        data class ReportOpened(val target: ReportTargetUiState) : Event

        data object ReportClosed : Event

        data class ReportSubmitted(val id: String) : Event

        data class RestartRequested(val visible: Boolean) : Event

        data object RestartConfirmed : Event

        data class VoiceBarChanged(val bar: VoiceBarUiState?) : Event

        data class TaskChipsReplaced(val ids: List<String>) : Event
    }

    /** 스낵바 효과는 시트를 유지한다(저장 = 대화 지속). [NavigateToPlanDay]·[NavigateToTodo]만 시트를 닫고 그 탭으로 간다. */
    sealed interface SideEffect : BaseContract.SideEffect {

        data class ReportDone(val message: UiText) : SideEffect

        data class ShowMessage(val message: UiText) : SideEffect

        data class NavigateToPlanDay(val date: String) : SideEffect

        data object NavigateToTodo : SideEffect

        data object RequestMicPermission : SideEffect

        /** "설정" 액션이 붙은 스낵바. 액션은 앱 정보 화면을 연다. */
        data object ShowMicPermissionSnackbar : SideEffect
    }
}

/**
 * [levels]는 0~1 소리 크기를 오래된 것부터 담고, 막대 칸 수를 넘으면 앞에서 버린다.
 * [transcript]는 인식기가 먼저 끝나 보내기를 기다리는 글이다.
 */
internal data class VoiceBarUiState(
    val elapsedSeconds: Int = 0,
    val levels: List<Float> = emptyList(),
    val transcript: String? = null,
)
