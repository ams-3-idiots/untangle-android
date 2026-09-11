package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.chat.domain.model.ChatRecord
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.Task

internal interface ChatContract {

    data class State(
        val history: List<ChatMessage> = emptyList(),
        val turnSeq: Int = 0,
        val onboarding: Boolean = false,
        /** 온보딩 완주(카드 저장) — 완주 문구는 히스토리에, CTA와 입력 잠금은 아래 파생값이 맡는다. */
        val onboardingDone: Boolean = false,
        /**
         * 재시도를 소진한 온보딩 턴 — **턴 스코프다**: 다음 전송([Event.TurnSent])이 끈다. 계속
         * 켜져 있으면 나가는 문이 대화 중간에 남는다.
         */
        val onboardingStuck: Boolean = false,
        val pickTargets: List<SavedTodo> = emptyList(),
        val thinking: Boolean = false,
        val aiSessionId: String? = null,
        /** 서버 세션 목록의 로컬 사본 — 반영(`applyTurn`)을 거치지 않고 화면 목록만 바꾸지 않는다. */
        val sessionTasks: List<Task> = emptyList(),
        /** 마지막 턴이 준 선택지. */
        val options: List<String> = emptyList(),
        /** 인사 아래 진입 칩([쏟아내기]·[쪼개기]) 노출 — 첫 사용자 발화가 나가면 꺼진다. */
        val entryChips: Boolean = false,
        /** [쪼개기] 칩 뒤에 나열하는 오늘 활성 할 일. `null` = 미표시(빈 목록과 다르다). */
        val splitCandidates: List<SavedTodo>? = null,
        /**
         * 보관된 기록으로 이어 연 세션 — 입력바가 "이어서" 플레이스홀더를 고르는 신호다. 파생값이
         * 될 수 없는 이유: 이 프로세스에서 한 번이라도 보내면 꺼져야 하는데, 히스토리만 봐서는
         * 복원된 사용자 발화와 방금 보낸 발화가 구분되지 않는다.
         */
        val resumed: Boolean = false,
        val restartDialog: Boolean = false,
        val thumbsUpIds: Set<String> = emptySet(),
        val reportedIds: Set<String> = emptySet(),
        val reportTargetId: String? = null,
        val userName: String? = null,
    ) : BaseContract.State {

        val messages: List<ChatMessage> get() = history + activeSegment(this)

        /** 되돌리기 아이콘 노출 — 이번 세션에 되돌릴 대화(사용자 발화)가 있을 때만. */
        val undoVisible: Boolean get() = history.any { it is ChatMessage.User }

        /** [쪼개기] 칩은 쪼갤 것이 있을 때만 — 오늘 활성이 0개면 고를 대상이 없다. */
        val splitChipVisible: Boolean get() = entryChips && pickTargets.isNotEmpty()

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

        data class ReportMessage(val id: String) : Intent

        data class SubmitReport(val typeIndex: Int, val detailText: String?) : Intent

        data object DismissReport : Intent

        /**
         * [쏟아내기] 칩. [introIndex]는 안내 3종 중 뽑힌 자리 — 기본값이 뽑고, 테스트가 고정한다
         * (`Random` 주입은 Hilt 바인딩을 하나 더 만들 뿐이다).
         */
        data class TapDumpChip(val introIndex: Int = DUMP_INTROS.indices.random()) : Intent

        data object TapSplitChip : Intent

        /** 홈 카드 [쪼개기] 진입 — 제목을 읽어 `{제목} 쪼개줘` 턴을 보낸다. */
        data class EnterSplitTarget(val itemId: String) : Intent

        data class ToggleDumpItem(val cardId: String, val taskId: String) : Intent

        data class SaveDumpCard(val cardId: String) : Intent

        data class RegenerateSplit(val cardId: String) : Intent

        /** 「할 일 수정」 시트가 확정한 값 — 저장 전 카드의 로컬 초안만 바꾼다(서버·Room 전송 없음). */
        data class EditSplitCard(
            val cardId: String,
            val parent: CardTask,
            val subtasks: List<CardSubtask>,
        ) : Intent

        data class SaveSplitCard(val cardId: String) : Intent

        data object RequestRestart : Intent

        data object DismissRestart : Intent

        data object ConfirmRestart : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class EntryResolved(val candidates: List<SavedTodo>) : Event

        data class TurnSent(val text: String) : Event

        data class TurnReceived(
            val turn: ChatTurn,
            val sessionId: String,
            val tasks: List<Task>,
            /**
             * [더 쪼개기]로 보낸 턴이면 누른 카드. State 대신 이 이벤트에 실어 턴 밖으로 새지 않게
             * 한다 — 답이 쪼개기가 아니거나 턴이 실패해도 따로 비울 곳이 없다.
             */
            val regenerateCardId: String?,
        ) : Event

        data class TurnFailed(val sessionExpired: Boolean) : Event

        data class ConversationRestored(val record: ChatRecord) : Event

        data object OnboardingStarted : Event

        data class ThumbsUpToggled(val id: String) : Event

        data class ReportOpened(val id: String) : Event

        data object ReportClosed : Event

        data class ReportSubmitted(val id: String) : Event

        data object FlowReset : Event

        data class UserNameChanged(val name: String?) : Event

        data class DumpChipTapped(val intro: String) : Event

        data class SplitChipTapped(val candidates: List<SavedTodo>) : Event

        data class DumpItemToggled(val cardId: String, val taskId: String) : Event

        data class DumpCardSaved(val cardId: String) : Event

        data class SplitCardEdited(
            val cardId: String,
            val parent: CardTask,
            val subtasks: List<CardSubtask>,
        ) : Event

        data class SplitCardSaved(val cardId: String) : Event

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
