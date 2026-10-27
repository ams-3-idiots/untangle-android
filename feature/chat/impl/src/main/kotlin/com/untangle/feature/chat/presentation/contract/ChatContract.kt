package com.untangle.feature.chat.presentation.contract

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.chat.ChatChip
import com.untangle.feature.chat.domain.model.ChatResponse
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.presentation.activeSegment
import com.untangle.feature.chat.presentation.contract.constants.BUNDLE_SKIPPED
import com.untangle.feature.chat.presentation.contract.constants.SplitIntro
import com.untangle.feature.chat.presentation.contract.constants.bundleAnswerText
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
        /** 활성 묶음에 답하는 진행 상태 — 메모리에만 있어 프로세스가 죽으면 첫 질문·빈 답으로 돌아간다. */
        val bundleProgress: BundleProgressUiState? = null,
        /** 활성 묶음을 받은 지 24시간이 지났다고 VM이 이 시계로 읽은 값 — 저장하지 않아 시계가 되돌아오면 풀린다. */
        val bundleExpired: Boolean = false,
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

        /**
         * 지금 답할 질문 묶음 — 마지막 발화(AI·사용자)가 묶음을 가진 AI 메시지일 때만. 기록에서 매번 파생하고
         * 따로 저장하지 않는다: 사용자 메시지(직접 보낸 글·묶음 답)가 붙으면 그 묶음은 더 이상 활성이 아니다.
         */
        val activeBundle: MessageUiState.Ai? get() = sessionHistory.history.activeBundle()

        val bundleReadOnly: Boolean get() = activeBundle?.let { it.bundleClosed || bundleExpired } == true

        /** 응답을 기다리는 동안엔 막 보낸 묶음 답이 아직 기록에 착지하지 않아 활성 묶음이 남아 있을 수 있다. */
        val bundlePanelVisible: Boolean
            get() = activeBundle != null && !loading && bundleProgress != null && bundleProgress.panel != BundlePanel.CLOSED

        val bundleReopenVisible: Boolean
            get() = activeBundle != null && !loading && bundleProgress?.panel == BundlePanel.CLOSED

        /** 완료가 말풍선으로 남길 묶음 답 — 답하지 않았거나 공백뿐인 직접 작성은 [BUNDLE_SKIPPED]. */
        val bundleAnswerText: String?
            get() {
                val questions = activeBundle?.questions ?: return null
                val answers = bundleProgress?.answers.orEmpty()
                return bundleAnswerText(questions.mapIndexed { i, q -> q.text to (answers[i].answerText() ?: BUNDLE_SKIPPED) })
            }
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
            val preset: String? = null,
            val arguments: List<String> = emptyList(),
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

        data class DecideProposal(val cardId: String, val accept: Boolean) : Intent

        data class UndoProposal(val cardId: String) : Intent

        data class ReopenProposal(val cardId: String) : Intent

        /** 수정 시트가 확정한 값 — 결정 전 카드의 제안 값만 바꾸고, 수락이 그 값을 반영한다. */
        data class EditProposal(
            val cardId: String,
            val after: TaskUiState,
            val subtasks: List<SubtaskUiState>,
        ) : Intent

        /** 저장 안내 칩 — [plannedFor]가 null이면 할 일 탭, 있으면 그 날짜의 계획 탭이다. */
        data class OpenPlacement(val plannedFor: String?) : Intent

        data object LoadMore : Intent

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

        /** 지금 보는 질문의 답. 선택지는 잠깐 뒤, 건너뛰기는 바로 다음 질문으로 넘어간다(마지막 질문은 넘어가지 않는다). */
        data class AnswerBundleQuestion(val answer: BundleAnswer) : Intent

        data class ShowBundleQuestion(val index: Int) : Intent

        data class ChangeBundlePanel(val panel: BundlePanel) : Intent

        /** 패널의 완료 — 활성 묶음의 모든 질문에 대한 답을 한 번에 제출한다. */
        data object SubmitBundle : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class ConversationLoaded(val window: SessionHistoryWindow, val bundleExpired: Boolean) : Event

        data class BundleExpiryChecked(val expired: Boolean) : Event

        data object ConversationCleared : Event

        data class EntryResolved(val targets: List<TaskUiState>) : Event

        data class TurnSent(val clearsChips: Boolean) : Event

        data class TaskTitlesLoaded(val titles: Map<String, String?>) : Event

        data class TurnReceived(val turn: ChatResponse) : Event

        data object TurnFailed : Event

        data class ThumbsUpToggled(val id: String) : Event

        data class ReportOpened(val target: ReportTargetUiState) : Event

        data object ReportClosed : Event

        data class ReportSubmitted(val id: String) : Event

        data class RestartRequested(val visible: Boolean) : Event

        data object RestartConfirmed : Event

        data class VoiceBarChanged(val bar: VoiceBarUiState?) : Event

        data class TaskChipsReplaced(val ids: List<String>) : Event
        data class BundleProgressChanged(val progress: BundleProgressUiState) : Event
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

/** [key]는 대화 id와 묶음 AI 메시지 id다 — 결과 버블 id는 새 대화에서 다시 1부터 세어 겹친다. */
internal fun List<MessageUiState>.activeBundle(): MessageUiState.Ai? =
    (lastOrNull { it is MessageUiState.Ai || it is MessageUiState.User } as? MessageUiState.Ai)
        ?.takeIf { it.questions.isNotEmpty() && it.questionSetId != null }

internal data class BundleProgressUiState(
    val key: Pair<String, String>,
    val index: Int = 0,
    val answers: Map<Int, BundleAnswer> = emptyMap(),
    val panel: BundlePanel = BundlePanel.OPEN,
)

internal sealed interface BundleAnswer {
    data class Option(val id: Int, val text: String) : BundleAnswer
    data object Skipped : BundleAnswer
    data class Written(val text: String) : BundleAnswer
}

internal enum class BundlePanel { OPEN, CLOSED }

/** 묶음 답에 실릴 답 — 건너뛰었거나 비어 있으면 null. 줄바꿈은 [bundleAnswerText]가 편다. */
internal fun BundleAnswer?.answerText(): String? = when (this) {
    is BundleAnswer.Option -> text
    is BundleAnswer.Written -> text.trim().ifEmpty { null }
    BundleAnswer.Skipped, null -> null
}
