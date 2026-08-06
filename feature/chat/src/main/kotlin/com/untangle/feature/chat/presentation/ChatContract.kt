package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.model.Importance
import com.untangle.core.navigation.ChatStartMode
import com.untangle.feature.chat.domain.model.DAILY_TASK_CAP
import com.untangle.feature.chat.domain.model.SavedTodo

internal const val BD_PICK_LIMIT = DAILY_TASK_CAP

internal interface ChatContract {

    data class State(
        val history: List<ChatMessage> = emptyList(),
        val chipEntered: Boolean = false,
        val introShown: Boolean = false,
        val turnSeq: Int = 0,
        val onboarding: Boolean = false,
        val entry: ChatEntry = ChatEntry.Standard,
        val pickLimit: Int = BD_PICK_LIMIT,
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
         * 턴 스코프 — fresh-State 재구성 분기의 승계 목록에 **넣지 말 것**: [freeze]가 안내 버블을
         * 히스토리에 남기므로, 값이 살아남으면 [activeSegment]가 같은 버블을 한 번 더 그린다.
         */
        val onboardingFailure: OnboardingAiFailure? = null,
        val whatNowRec: WhatNowRecommendation? = null,
        val aiSessionId: String? = null,
        val checkedCardIds: Set<String> = emptySet(),
        val pickLimitHit: Boolean = false,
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

        /** 타 모드가 true인 이유: [ChatViewModel.onCommit]의 체크 필터가 전 모드에 돈다. */
        fun isChecked(id: String): Boolean =
            if (mode == ChatMode.BrainDump) id in checkedCardIds else true

        val commitCount: Int get() = visibleCards.count { isChecked(it.id) }

        val canStartPick: Boolean get() = commitCount in 1..pickLimit

        /** 렌더 조건을 다시 쓰지 않고 [activeSegment]를 읽는다 — 노출 계측이 화면과 갈리면 안 된다. */
        val splitPickVisible: Boolean get() = activeSegment(this).any { it is ChatMessage.SplitPick }

        val inputEnabled: Boolean
            get() = entry != ChatEntry.AllDone &&
                !(mode == ChatMode.Split && splitTarget == null && pickTargets.isNotEmpty()) &&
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

        data object ConfirmSplitPick : Intent

        data object DeclineSplit : Intent

        data object GoHome : Intent

        data object SheetClosed : Intent

        data object Commit : Intent

        data class ThumbsUp(val id: String) : Intent

        data class ReportMessage(val id: String) : Intent

        /** [typeIndex]는 [com.untangle.feature.chat.domain.model.ReportType] 선언 순서와 인덱스 정렬. */
        data class SubmitReport(val typeIndex: Int, val detailText: String?) : Intent

        data object DismissReport : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class EntryResolved(
            val entry: ChatEntry,
            val candidates: List<SavedTodo>,
            val pickLimit: Int,
        ) : Event

        data class ModeSelected(val mode: ChatMode) : Event

        data class PickLimitRefreshed(val pickLimit: Int) : Event

        data class ContextEntered(
            val id: String,
            val title: String,
            val echoTitle: Boolean = false,
        ) : Event

        data class SplitTargetCreated(val id: String, val title: String) : Event

        data class SplitTargetRejected(val title: String) : Event

        data class TurnSubmitted(val text: String) : Event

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
    }

    /**
     * Chat은 dismiss를 발화하지 않는다(저장=대화 지속, 닫기=host 시트의 스와이프/스크림) —
     * [NavigateHome]이 유일한 예외.
     */
    sealed interface SideEffect : BaseContract.SideEffect {

        data class ReportDone(val message: String) : SideEffect

        data class ShowMessage(val message: String) : SideEffect

        data object NavigateHome : SideEffect
    }
}
