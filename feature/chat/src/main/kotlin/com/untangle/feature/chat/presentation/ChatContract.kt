package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.ConversationWindow
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.presentation.contract.constants.DumpIntros
import com.untangle.feature.chat.presentation.contract.constants.Greeting
import com.untangle.feature.chat.presentation.contract.constants.OnboardingAsk
import com.untangle.feature.chat.presentation.contract.constants.OnboardingDone
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState

internal interface ChatContract {

    data class State(
        // 아래 여섯은 저장소 창([Event.ConversationLoaded])만 채운다 — 전사를 바꾸려면 저장소에 쓴다.
        val history: List<MessageUiState> = emptyList(),
        /** [history]와 같은 자리의 저장 행 seq — 전사 리스트 key. */
        val historySeqs: List<Int> = emptyList(),
        val hasMore: Boolean = false,
        val conversationId: String? = null,
        val aiSessionId: String? = null,
        val turnSeq: Int = 0,
        val onboarding: Boolean = false,
        /**
         * 재시도를 소진한 온보딩 턴 — **턴 스코프다**: 다음 전송([Event.TurnSent])이 끈다. 계속
         * 켜져 있으면 나가는 문이 대화 중간에 남는다.
         */
        val onboardingStuck: Boolean = false,
        val pickTargets: List<SavedTodo> = emptyList(),
        val thinking: Boolean = false,
        /** 서버 세션 목록의 로컬 사본 — 반영(`applyTurn`)을 거치지 않고 화면 목록만 바꾸지 않는다. */
        val sessionTasks: List<Task> = emptyList(),
        /** 마지막 턴이 준 선택지. */
        val options: List<String> = emptyList(),
        /** [쪼개기] 칩 뒤에 나열하는 오늘 활성 할 일. `null` = 미표시(빈 목록과 다르다). */
        val splitCandidates: List<SavedTodo>? = null,
        /**
         * 보관된 기록으로 이어 연 대화 — 입력바가 "이어서" 플레이스홀더를 고르는 신호다. 파생값이
         * 될 수 없는 이유: 이 프로세스에서 한 번이라도 보내면 꺼져야 하는데, 히스토리만 봐서는
         * 복원된 사용자 발화와 방금 보낸 발화가 구분되지 않는다.
         */
        val resumed: Boolean = false,
        val restartDialog: Boolean = false,
        val thumbsUpIds: Set<String> = emptySet(),
        val reportedIds: Set<String> = emptySet(),
        val reportTargetId: String? = null,
        val reportTarget: MessageUiState? = null,
    ) : BaseContract.State {

        val messages: List<MessageUiState> get() = history + activeSegment(this)

        /** 되돌리기 아이콘 노출 — 이번 대화에 되돌릴 사용자 발화가 있을 때만. */
        val undoVisible: Boolean get() = history.any { it is MessageUiState.User }

        /**
         * 인사 아래 진입 칩([쏟아내기]·[쪼개기]) — 인사가 남아 있고 사용자 발화가 아직 없을 때만. 칩을 고르면
         * 인사가 안내 문구로 바뀌어 칩도 함께 내려간다.
         */
        val entryChips: Boolean
            get() = history.none { it is MessageUiState.User } &&
                history.any { it is MessageUiState.Ai && it.id == Greeting.id }

        /** [쪼개기] 칩은 쪼갤 것이 있을 때만 — 오늘 활성이 0개면 고를 대상이 없다. */
        val splitChipVisible: Boolean get() = entryChips && pickTargets.isNotEmpty()

        /** 온보딩 첫 질문 아래 선택지 — 사용자가 아직 아무것도 보내지 않았을 때만. */
        val onboardingPicksVisible: Boolean
            get() = !thinking &&
                history.none { it is MessageUiState.User } &&
                history.any { it is MessageUiState.Ai && it.id == OnboardingAsk.id }

        /** 온보딩 완주 = 전사에 완주 문구가 있다 — 저장 행이라 프로세스 데스 복원 뒤에도 남는다. */
        val onboardingDone: Boolean
            get() = history.any { it is MessageUiState.Ai && it.id == OnboardingDone.id }

        /**
         * 강제 온보딩 시트를 나가는 문 — 완주했거나, AI가 재시도를 소진했거나. 뒤쪽에서 입력을
         * 닫지 않는 이유: 다시 적어 보는 것이 그 상황의 유일한 회복 수단이다.
         */
        val homeCtaVisible: Boolean get() = onboardingDone || onboardingStuck

        val inputEnabled: Boolean get() = !onboardingDone
    }

    sealed interface Intent : BaseContract.Intent {

        data class Enter(val onboarding: Boolean = false) : Intent

        data class SendTurn(val text: String) : Intent

        data object GoHome : Intent

        data class ThumbsUp(val id: String) : Intent

        data class ReportMessage(val id: String, val target: MessageUiState) : Intent

        data class SubmitReport(val typeIndex: Int, val detailText: String?) : Intent

        data object DismissReport : Intent

        /** [쏟아내기] 칩. [introIndex]는 안내 3종 중 뽑힌 자리 — 기본값이 뽑는다. */
        data class TapDumpChip(val introIndex: Int = DumpIntros.indices.random()) : Intent

        data object TapSplitChip : Intent

        /** 홈 카드 [쪼개기] 진입 — 제목을 읽어 `{제목} 쪼개줘` 턴을 보낸다. */
        data class EnterSplitTarget(val itemId: String) : Intent

        data class ToggleDumpItem(val cardId: String, val taskId: String) : Intent

        data class SaveDumpCard(val cardId: String) : Intent

        data class RegenerateSplit(val cardId: String) : Intent

        /** 「할 일 수정」 시트가 확정한 값 — 저장 전 카드의 초안만 바꾼다(할 일 목록·서버에는 쓰지 않는다). */
        data class EditSplitCard(
            val cardId: String,
            val parent: TaskUiState,
            val subtasks: List<SubtaskUiState>,
        ) : Intent

        data class SaveSplitCard(val cardId: String) : Intent

        data object LoadMore : Intent

        data object RequestRestart : Intent

        data object DismissRestart : Intent

        data object ConfirmRestart : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class ConversationLoaded(val window: ConversationWindow) : Event

        data class EntryResolved(val candidates: List<SavedTodo>) : Event

        data object TurnSent : Event

        data class TurnReceived(val turn: ChatTurn, val tasks: List<Task>) : Event

        data object TurnFailed : Event

        data object OnboardingStarted : Event

        data class ThumbsUpToggled(val id: String) : Event

        data class ReportOpened(val id: String, val target: MessageUiState) : Event

        data object ReportClosed : Event

        data class ReportSubmitted(val id: String) : Event

        data object FlowReset : Event

        data class SplitChipTapped(val candidates: List<SavedTodo>) : Event

        data class RestartRequested(val visible: Boolean) : Event

        data object RestartConfirmed : Event
    }

    /**
     * Chat은 dismiss를 발화하지 않는다(저장=대화 지속, 닫기=host 시트의 스와이프/스크림) — 두
     * 스낵바 효과는 시트를 유지한다.
     */
    sealed interface SideEffect : BaseContract.SideEffect {

        data class ReportDone(val message: UiText) : SideEffect

        data class ShowMessage(val message: UiText) : SideEffect

        /** "dismiss 미발화" 계약의 **유일한 명시적 예외** — 온보딩 플로우는 CTA로 끝난다. */
        data object NavigateHome : SideEffect
    }
}
