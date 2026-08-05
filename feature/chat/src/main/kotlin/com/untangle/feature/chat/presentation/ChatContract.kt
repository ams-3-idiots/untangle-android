package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.model.Importance
import com.untangle.core.navigation.ChatStartMode
import com.untangle.feature.chat.domain.model.DAILY_TASK_CAP
import com.untangle.feature.chat.domain.model.SavedTodo

/** 기준선일 뿐 — 세션의 실제 상한은 오늘 배정분을 뺀 [ChatContract.State.pickLimit]다. */
internal const val BD_PICK_LIMIT = DAILY_TASK_CAP

internal interface ChatContract {

    /**
     * @param history [freeze]가 누적하는 비대화형 턴(`SavedStateHandle`로 프로세스 데스 생존) —
     *   live marker(Typing/Confirmation/Feedback/SplitPick 등)는 **절대 담지 않는다**.
     * @param turnSeq 결과 버블/카드 id의 턴 스코프 키([resultId]). 새 AI 턴을 시작하는 분기에서만
     *   +1, fresh-State 분기는 승계만, [Event.FlowReset]·[Event.OnboardingStarted]만 0 리셋
     *   ([thumbsUpIds]도 함께 비워 재사용될 id에 유령 상태가 남지 않게).
     * @param splitTargetId 담기는 하위 할일의 `parentId`. [splitTarget]은 그 제목(null = write-first).
     * @param aiSessionId 이어갈 decompose 세션이자 **신고 correlation id** — 백엔드가 조회하므로
     *   다른 값을 보내면 `404 ai session not found`.
     * @param pickTargets 진입 판정(오늘의 미완료)과 BD 저장 직후(방금 저장분)가 같은 자리에 온다.
     */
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

        /** 커밋 필터는 전 모드에 돌므로, 체크박스가 없는 모드가 true가 아니면 카드가 통째로 탈락한다. */
        fun isChecked(id: String): Boolean =
            if (mode == ChatMode.BrainDump) id in checkedCardIds else true

        val commitCount: Int get() = visibleCards.count { isChecked(it.id) }

        val canStartPick: Boolean get() = commitCount in 1..pickLimit

        /** 렌더 조건을 다시 쓰지 않고 [activeSegment] 결과를 읽는다 — 안 보인 노출이 기록되지 않게. */
        val splitPickVisible: Boolean get() = activeSegment(this).any { it is ChatMessage.SplitPick }

        val inputEnabled: Boolean
            get() = entry != ChatEntry.AllDone &&
                !(mode == ChatMode.Split && splitTarget == null && pickTargets.isNotEmpty())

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

        /**
         * 진입 우선순위 `onboarding` > [itemId] > [startMode] — 겹쳐 실행하면 세그먼트가 두 벌로
         * 갈라진다. 전부 없으면 오늘 배정 개수로 자동 판정.
         */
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

        /** 프로세스 데스는 이 신호 없이 사라진다 — 끝나지 않은 쪼개기 기록엔 그만큼 구멍이 있다. */
        data object SheetClosed : Intent

        data object Commit : Intent

        data class ThumbsUp(val id: String) : Intent

        data class ReportMessage(val id: String) : Intent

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

        /** [echoTitle]은 split-pick에서만 true — 컨텍스트 진입은 진입 파라미터라 echo할 답이 없다. */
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

        /** 첫 진입·재진입·복원이 모두 오는 단일 재구성 경로 — 조회할 stage가 없어 파라미터도 없다. */
        data object OnboardingStarted : Event

        data class SplitPickToggled(val id: String) : Event

        data object SplitSkipped : Event

        data class CardDetailOpened(val id: String) : Event

        data object CardDetailClosed : Event

        data class CardDraftUpdated(val id: String, val draft: CardDraft) : Event

        data class ThumbsUpToggled(val id: String) : Event

        data class ReportOpened(val id: String) : Event

        data object ReportClosed : Event

        /** 서버가 **접수한** 신고만 — 실패한 제출은 dispatch되지 않아 재신고할 수 있다. */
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

        data class Committed(
            val count: Int,
            val title: String?,
            val savedTasks: List<SavedTodo> = emptyList(),
        ) : Event

        data class UserNameChanged(val name: String?) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data class ReportDone(val message: String) : SideEffect

        data class ShowMessage(val message: String) : SideEffect

        data object NavigateHome : SideEffect
    }
}
