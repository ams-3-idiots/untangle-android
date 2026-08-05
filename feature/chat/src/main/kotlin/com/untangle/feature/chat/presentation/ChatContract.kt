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
     * @param introShown 인트로가 이미 히스토리에 얼려져 있다 — mid-flow 새 턴에서 [activeSegment]가
     *   다시 붙이면 두 번 보인다(fresh-State 분기는 false = 재노출이 맞다).
     * @param turnSeq 결과 버블/카드 id의 턴 스코프 키([resultId]). 새 AI 턴을 시작하는 reduce
     *   분기에서만 +1(턴 진행 중엔 불변 = 👍 유지), fresh-State 분기는 승계만,
     *   [Event.FlowReset]·[Event.OnboardingStarted]만 0 리셋([thumbsUpIds]도 함께 비워 재사용될
     *   id에 유령 상태가 남지 않게).
     * @param splitTargetId 담기는 하위 할일의 `parentId`. [splitTarget]은 그 제목(null = write-first).
     * @param aiSessionId 이어갈 decompose 세션이자 **신고 correlation id** — 백엔드가 조회하므로
     *   다른 값을 보내면 `404 ai session not found`.
     * @param onboarding 모든 fresh-State reduce 분기가 보존한다([userName] 규율과 동일).
     * @param savedTasks 최근 BD commit이 저장한 행 — 선택 카드가 렌더하는 목록은 [pickTargets]다
     *   (저장 직후엔 둘이 같다).
     * @param entry 기본 [ChatEntry.Standard] = 정책 미개입이자 판정 도착 전의 자리.
     * @param pickTargets 진입 판정(오늘의 미완료)과 BD 저장 직후(방금 저장분)가 같은 자리에
     *   들어온다 — 의미가 하나라 필드를 나누지 않았다.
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

        /**
         * BrainDump 카드만 체크박스를 갖는다 — [ChatViewModel.onCommit]의 필터는 전 모드에 도므로
         * 다른 모드가 true로 읽히지 않으면 그 카드들이 커밋에서 탈락한다.
         */
        fun isChecked(id: String): Boolean =
            if (mode == ChatMode.BrainDump) id in checkedCardIds else true

        val commitCount: Int get() = visibleCards.count { isChecked(it.id) }

        val canStartPick: Boolean get() = commitCount in 1..pickLimit

        /**
         * 렌더 조건을 다시 쓰지 않고 [activeSegment] 결과를 읽는다 — 노출 계측이 화면과 어긋나면
         * 실제로 보인 적 없는 노출이 기록된다.
         */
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
         * 진입 우선순위 `onboarding` > [itemId] > [startMode] — 서로 다른 진입 계약이라 겹쳐
         * 실행하면 세그먼트가 두 벌로 갈라진다. 전부 없으면 오늘 배정 개수로 자동 판정.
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

        /** 온보딩에선 무시된다 — 온보딩은 쪼개기 1회를 요구한다. */
        data object DeclineSplit : Intent

        data object GoHome : Intent

        /**
         * 상태를 바꾸지 않고 **끝나지 않은 쪼개기**만 기록한다. 설정 변경 재생성은 닫힘이 아니고,
         * 프로세스 데스는 이 신호 없이 사라진다.
         */
        data object SheetClosed : Intent

        data object Commit : Intent

        data class ThumbsUp(val id: String) : Intent

        data class ReportMessage(val id: String) : Intent

        /** [typeIndex]는 `ReportType` 선언 순서와 인덱스 정렬. */
        data class SubmitReport(val typeIndex: Int, val detailText: String?) : Intent

        data object DismissReport : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        /**
         * 진입 직후와 저장/스킵 직후가 **같은 경로**로 들어와 안내가 한 벌이다. 판정에 필요한 조회는
         * 순수하지 않으므로(Room) ViewModel이 미리 끝내고 결과만 실어 보낸다.
         */
        data class EntryResolved(
            val entry: ChatEntry,
            val candidates: List<SavedTodo>,
            val pickLimit: Int,
        ) : Event

        data class ModeSelected(val mode: ChatMode) : Event

        /**
         * 대화를 끊지 않고 [State.pickLimit]만 갱신한다 — 판정 전체를 다시 도는 [EntryResolved]와
         * 달리 안내 턴을 붙이지 않는다.
         */
        data class PickLimitRefreshed(val pickLimit: Int) : Event

        /**
         * 컨텍스트 진입과 split-pick 확정이 공유한다 — 이벤트를 나누면 같은 fresh-State 재구성이 두
         * 벌로 갈라진다. [echoTitle]은 split-pick에서만 true(대화 중에 고른 답이라 유저 말풍선으로
         * 남아야 반응이 보인다; 컨텍스트 진입은 진입 파라미터라 echo가 없다).
         */
        data class ContextEntered(
            val id: String,
            val title: String,
            val echoTitle: Boolean = false,
        ) : Event

        data class SplitTargetCreated(val id: String, val title: String) : Event

        /** 적은 제목은 echo로 남기고 대화를 대상 없는 idle로 되돌린다(다음 안내는 재판정이 붙인다). */
        data class SplitTargetRejected(val title: String) : Event

        data class TurnSubmitted(val text: String) : Event

        data class SplitContinued(val text: String) : Event

        data class CardToggled(val id: String) : Event

        /**
         * 첫 진입·재진입·프로세스 데스 복원이 모두 오는 **단일 순수 재구성** 경로 — 조회할 stage가
         * 없어 파라미터도 없다(강제는 최초 1회 세션이라 셋이 같은 결과가 맞다).
         */
        data object OnboardingStarted : Event

        data class SplitPickToggled(val id: String) : Event

        /** echo까지만 남기고 끝맺지 않는다 — 다음 안내는 곧이어 오는 [EntryResolved]가 붙인다. */
        data object SplitSkipped : Event

        data class CardDetailOpened(val id: String) : Event

        data object CardDetailClosed : Event

        data class CardDraftUpdated(val id: String, val draft: CardDraft) : Event

        data class ThumbsUpToggled(val id: String) : Event

        data class ReportOpened(val id: String) : Event

        data object ReportClosed : Event

        /** 서버가 **접수한** 신고만 — 실패한 제출은 dispatch되지 않아 재신고할 수 있다. */
        data class ReportSubmitted(val id: String) : Event

        /**
         * 대화를 인사 한 줄만 남기고 처음부터 세운다 — 이것만으로는 아무 선택지도 그려지지 않고,
         * 뒤이어 [EntryResolved]가 그 상황의 안내를 얹는다.
         */
        data object FlowReset : Event

        data object Regenerated : Event

        data object ThinkingStarted : Event

        /** Split 질문 턴은 [cards]가 비고 [options]만 온다. */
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

        /** [savedTasks](BrainDump 전용)가 저장 행을 삽입 순서로 실어 split-pick 후보가 된다. */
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

        /** "chat은 dismiss를 발화하지 않는다" 계약의 **유일한 예외** — 온보딩은 CTA로 끝난다. */
        data object NavigateHome : SideEffect
    }
}
