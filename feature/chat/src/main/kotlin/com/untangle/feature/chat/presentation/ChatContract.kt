package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.core.navigation.ChatStartMode
import com.untangle.feature.chat.domain.model.ChatRecord
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.Importance
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.SessionTask

internal interface ChatContract {

    data class State(
        val history: List<ChatMessage> = emptyList(),
        val chipEntered: Boolean = false,
        val introShown: Boolean = false,
        val turnSeq: Int = 0,
        val onboarding: Boolean = false,
        val entry: ChatEntry = ChatEntry.Standard,
        val pickTargets: List<SavedTodo> = emptyList(),
        val mode: ChatMode = ChatMode.None,
        val splitTarget: String? = null,
        val splitTargetId: String? = null,
        val fromContext: Boolean = false,
        val userText: String? = null,
        val thinking: Boolean = false,
        val resultVisible: Boolean = false,
        val assistantText: String? = null,
        val resultCards: List<SuggestionCard> = emptyList(),
        val splitOptions: List<String> = emptyList(),
        /**
         * 온보딩 분해 실패 안내 단계 — **턴 스코프다**: fresh-State 재구성 분기의 승계 목록
         * ([onboarding]·[userName]·[entry]·[pickTargets])에 **넣지 말 것**. [freeze]는
         * `Ai`를 히스토리에 보존하므로, 안내 버블이 얼려진 뒤에도 이 값이 남아 있으면 [activeSegment]가
         * 같은 버블을 한 번 더 그린다.
         */
        val onboardingFailure: OnboardingAiFailure? = null,
        val whatNowRec: WhatNowRecommendation? = null,
        val aiSessionId: String? = null,
        /** 서버 세션 목록의 로컬 사본 — 반영(`applyTurn`)을 거치지 않고 화면 목록만 바꾸지 않는다. */
        val sessionTasks: List<SessionTask> = emptyList(),
        /** 마지막 턴이 준 선택지. */
        val options: List<String> = emptyList(),
        /** 인사 아래 진입 칩([쏟아내기]·[쪼개기]) 노출 — 첫 사용자 발화가 나가면 꺼진다. */
        val entryChips: Boolean = false,
        /** [쪼개기] 칩 뒤에 나열하는 오늘 활성 할 일. `null` = 미표시(빈 목록과 다르다). */
        val splitCandidates: List<SavedTodo>? = null,
        /**
         * 보관된 기록으로 이어 연 세션 — 입력바가 "이어서" 플레이스홀더를 고르는 신호다. 파생값이
         * 될 수 없는 이유: 이 프로세스에서 한 번이라도 보내면 꺼져야 하는데, 히스토리만 봐서는
         * 복원된 사용자 발화와 방금 보낸 발화가 구분되지 않는다(fresh-State 재구성이 끈다).
         */
        val resumed: Boolean = false,
        val restartDialog: Boolean = false,
        val checkedCardIds: Set<String> = emptySet(),
        val savedTasks: List<SavedTodo> = emptyList(),
        val splitPickId: String? = null,
        val cardDrafts: Map<String, CardDraft> = emptyMap(),
        val detailCardId: String? = null,
        val committed: Boolean = false,
        val savedCount: Int = 0,
        val savedTitle: String? = null,
        val thumbsUpIds: Set<String> = emptySet(),
        val reportedIds: Set<String> = emptySet(),
        val reportTargetId: String? = null,
        val userName: String? = null,
    ) : BaseContract.State {

        val messages: List<ChatMessage> get() = history + activeSegment(this)

        val visibleCards: List<SuggestionCard> get() = resultCards

        fun isChecked(id: String): Boolean =
            if (mode == ChatMode.BrainDump) id in checkedCardIds else true

        val commitCount: Int get() = visibleCards.count { isChecked(it.id) }

        /** 되돌리기 아이콘 노출 — 이번 세션에 되돌릴 대화(사용자 발화)가 있을 때만. */
        val undoVisible: Boolean get() = history.any { it is ChatMessage.User }

        /** [쪼개기] 칩은 쪼갤 것이 있을 때만 — 오늘 활성이 0개면 고를 대상이 없다. */
        val splitChipVisible: Boolean get() = entryChips && pickTargets.isNotEmpty()

        val canStartPick: Boolean get() = commitCount >= 1

        /**
         * 렌더 조건을 다시 쓰지 않고 [activeSegment] 결과를 읽는다 — 노출 계측이 화면과 어긋나면
         * 후보 노출의 대조군이 실제와 다른 집합이 된다.
         */
        val splitPickVisible: Boolean get() = activeSegment(this).any { it is ChatMessage.SplitPick }

        val inputEnabled: Boolean
            get() = !(mode == ChatMode.Split && splitTarget == null && pickTargets.isNotEmpty()) &&
                !(onboarding && committed)

        fun effectiveDraft(card: SuggestionCard): CardDraft = cardDrafts[card.id]
            ?: CardDraft(
                title = card.title,
                memo = card.memo.orEmpty(),
                importance = card.importance,
                minutes = card.estimateMinutes,
            )

        fun effectiveTitle(card: SuggestionCard): String = effectiveDraft(card).title
    }

    sealed interface Intent : BaseContract.Intent {

        data class Enter(
            val itemId: String?,
            val onboarding: Boolean = false,
            val startMode: ChatStartMode? = null,
        ) : Intent

        data class SelectMode(val mode: ChatMode) : Intent

        data class Send(val text: String) : Intent

        data class SendTurn(val text: String) : Intent

        data class ToggleCard(val id: String) : Intent

        data class OpenCardDetail(val id: String) : Intent

        data object CloseCardDetail : Intent

        data class UpdateCardDraft(
            val id: String,
            val title: String,
            val memo: String,
            val importance: Importance,
            val minutes: Int?,
        ) : Intent

        data object Regenerate : Intent

        data class ToggleSplitPick(val id: String) : Intent

        /** `addSplitTarget` 없음 — 이미 Room에 있는 task라 다시 add하면 중복 저장이다. */
        data object ConfirmSplitPick : Intent

        /** Split-pick [아직 없어] — 쪼개기 스킵. 온보딩에선 무시된다(온보딩은 쪼개기 1회 필수). */
        data object DeclineSplit : Intent

        data object GoHome : Intent

        /** 설정 변경으로 인한 재생성은 닫힘이 아니고, 프로세스 데스는 이 신호 없이 사라진다. */
        data object SheetClosed : Intent

        data object Commit : Intent

        data class ThumbsUp(val id: String) : Intent

        data class ReportMessage(val id: String) : Intent

        data class SubmitReport(val typeIndex: Int, val detailText: String?) : Intent

        data object DismissReport : Intent

        /** 새 대화 — 보관된 기록·세션을 버리고 빈 세션으로 돌아간다. */
        data object Refresh : Intent

        /**
         * [쏟아내기] 칩. [introIndex]는 안내 3종 중 뽑힌 자리 — 기본값이 뽑고, 테스트가 고정한다
         * (`Random` 주입은 Hilt 바인딩을 하나 더 만들 뿐이다).
         */
        data class TapDumpChip(val introIndex: Int = DUMP_INTROS.indices.random()) : Intent

        data object TapSplitChip : Intent

        /**
         * 홈 카드 [쪼개기] 진입 — 제목을 읽어 `{제목} 쪼개줘` 턴을 보낸다. 옛 [Enter]`(itemId)`의
         * 4모드 분해 경로와 별개다(그쪽은 #309에서 지운다).
         */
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

        data class EntryResolved(
            val entry: ChatEntry,
            val candidates: List<SavedTodo>,
        ) : Event

        data class ModeSelected(val mode: ChatMode) : Event

        /**
         * [echoTitle]: split-pick은 대화 중에 **고른 답**이라 제목을 유저 말풍선으로 남겨야 반응이
         * 보이고(정본 418:22293), 컨텍스트 진입은 진입 파라미터라 echo 없음.
         */
        data class ContextEntered(
            val id: String,
            val title: String,
            val echoTitle: Boolean = false,
        ) : Event

        data class SplitTargetCreated(val id: String, val title: String) : Event

        data class TurnSubmitted(val text: String) : Event

        data class TurnSent(val text: String) : Event

        data class TurnReceived(
            val turn: ChatTurn,
            val sessionId: String,
            val tasks: List<SessionTask>,
        ) : Event

        data class TurnFailed(val sessionExpired: Boolean) : Event

        data class ConversationRestored(val record: ChatRecord) : Event

        data class SplitContinued(val text: String) : Event

        data class CardToggled(val id: String) : Event

        data object OnboardingStarted : Event

        data class SplitPickToggled(val id: String) : Event

        data object SplitSkipped : Event

        data class CardDetailOpened(val id: String) : Event

        data object CardDetailClosed : Event

        data class CardDraftUpdated(val id: String, val draft: CardDraft) : Event

        data class ThumbsUpToggled(val id: String) : Event

        data class ReportOpened(val id: String) : Event

        data object ReportClosed : Event

        data class ReportSubmitted(val id: String) : Event

        data object FlowReset : Event

        data object Regenerated : Event

        data object ThinkingStarted : Event

        data class AiCardsRevealed(
            val assistantText: String,
            val cards: List<SuggestionCard>,
            val options: List<String>,
            val sessionId: String?,
        ) : Event

        data class WhatNowRevealed(
            val assistantText: String,
            val rec: WhatNowRecommendation,
            val sessionId: String?,
        ) : Event

        data object AiFailed : Event

        data class OnboardingDecomposeFailed(val willRetry: Boolean) : Event

        data class Committed(
            val count: Int,
            val title: String?,
            val savedTasks: List<SavedTodo> = emptyList(),
        ) : Event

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
