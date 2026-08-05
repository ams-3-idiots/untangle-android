package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.model.Importance
import com.untangle.core.common.ui.UiText
import com.untangle.core.navigation.ChatStartMode
import com.untangle.feature.chat.domain.model.DAILY_TASK_CAP
import com.untangle.feature.chat.domain.model.SavedTodo

/**
 * 정원 상수([DAILY_TASK_CAP])의 presentation 이름 — BD 픽 상한이자 진입 판정([ChatEntry])의
 * 기준선. 세션의 실제 상한은 오늘 배정분을 뺀 [ChatContract.State.pickLimit]다.
 */
internal const val BD_PICK_LIMIT = DAILY_TASK_CAP

internal interface ChatContract {

    /**
     * Immutable snapshot the screen renders from — [messages] = append-only [history] + live
     * [activeSegment].
     *
     * @param history append-only frozen 비대화형 턴([freeze]가 누적, `SavedStateHandle`로 프로세스
     *   데스 생존). Live marker(Typing/Confirmation/Feedback/SplitPick 등)는 절대 담지 않는다.
     * @param introShown 이 모드의 인트로가 이미 히스토리에 얼려져 있다 — mid-flow 새 턴에서
     *   [activeSegment]가 다시 붙이면 두 번 보인다(fresh-State 분기는 false = 재노출이 맞다).
     * @param turnSeq AI 턴 시퀀스 — 결과 버블/카드 id의 턴 스코프 키([resultId]); id가 고정이면 새
     *   턴이 직전 턴의 👍/신고 상태를 물려받는다. 새 AI 턴을 시작하는 reduce 분기에서만 +1(턴 진행
     *   중엔 불변 = 👍 유지), fresh-State 분기는 승계만, [Event.FlowReset]·[Event.OnboardingStarted]
     *   만 0 리셋([thumbsUpIds]도 함께 비어 재사용될 id에 유령 상태가 없다).
     * @param splitTargetId 확정된 Split 대상 todo id — 담긴 하위 할일의 `parentId`; [splitTarget]은
     *   그 제목(null = write-first prompt).
     * @param aiSessionId 서버 AI 세션 id — 이어갈 decompose 세션이자 신고 correlation id(백엔드가
     *   조회해 다른 값이면 `404 ai session not found`).
     * @param onboarding 강제 온보딩 챗 세션 — 온보딩 전용 턴·split-skip 가드를 게이트. 모든
     *   fresh-State reduce 분기가 보존한다([userName] 규율과 동일).
     * @param checkedCardIds 체크된 BrainDump 카드(기본 미체크·최대 [pickLimit]개); 타 모드 카드는
     *   체크박스 없이 항상 저장 — [isChecked] 참조.
     * @param savedTasks 최근 BD commit이 저장한 todo들(삽입 순서) — 저장 후 단계 판별용. 선택
     *   카드가 렌더하는 목록은 [pickTargets]다(저장 직후엔 둘이 같다).
     * @param cardDrafts per-card 편집값(카드 id 키, 커밋 값은 [effectiveDraft]) — 턴 스코프 id라
     *   직전 턴의 편집값이 새 턴 카드에 붙을 수 없고, 새 턴 분기가 맵도 비운다.
     * @param reportedIds 서버가 **접수한** 신고의 메시지 id(👎 완료 표시) — 실패한 제출은 마킹하지
     *   않아 재신고할 수 있다.
     * @param userName 인사 버블이 렌더 시점에 카피만 치환하는 사용자 이름(히스토리 시드 불변).
     * @param entry 진입 분기([ChatEntry]) — 저장/스킵 후 같은 경로로 재판정된다. 기본
     *   [ChatEntry.Standard] = 정책 미개입이자 판정 도착 전의 자리.
     * @param pickLimit 이 세션의 BD 픽 상한 = [BD_PICK_LIMIT] − 오늘 배정 수(0..3 클램프; 0 = 오늘
     *   자리가 없어 [canStartPick]이 빈 범위 = 저장 CTA 비활성).
     * @param pickTargets 쪼개기 선택 카드([ChatMessage.SplitPick])의 후보 — 진입 판정(오늘의
     *   미완료)과 BD 저장 직후(방금 저장분)가 같은 자리에 들어온다(의미가 하나라 필드 안 나눔).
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
        /**
         * 온보딩 분해 실패 안내 단계 — **턴 스코프다**: fresh-State 재구성 분기의 승계 목록
         * ([onboarding]·[userName]·[entry]·[pickLimit]·[pickTargets])에 **넣지 말 것**. [freeze]는
         * `Ai`를 히스토리에 보존하므로, 안내 버블이 얼려진 뒤에도 이 값이 남아 있으면 [activeSegment]가
         * 같은 버블을 한 번 더 그린다.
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

        /** The visible transcript: the append-only frozen [history] + the current mode's [activeSegment]. */
        val messages: List<ChatMessage> get() = history + activeSegment(this)

        val visibleCards: List<SuggestionCard> get() = resultCards

        /**
         * BrainDump 카드만 체크박스를 갖고 다른 모드 카드는 항상 저장이라 true로 읽힌다 —
         * [ChatViewModel.onCommit]의 필터가 전 모드에 돌아, 아니면 타 모드 카드가 커밋에서 탈락한다.
         */
        fun isChecked(id: String): Boolean =
            if (mode == ChatMode.BrainDump) id in checkedCardIds else true

        val commitCount: Int get() = visibleCards.count { isChecked(it.id) }

        /** BD 저장 CTA 활성 조건: 체크 1..[pickLimit]개(상한은 오늘 배정분만큼 줄어든다). */
        val canStartPick: Boolean get() = commitCount in 1..pickLimit

        /**
         * 쪼개기 대상 선택 카드가 지금 보이는가. 렌더 조건을 다시 쓰지 않고 [activeSegment] 결과를
         * 읽는다 — 노출 계측이 화면과 어긋나면 A 가설의 대조군이 실제와 다른 집합이 된다.
         */
        val splitPickVisible: Boolean get() = activeSegment(this).any { it is ChatMessage.SplitPick }

        /**
         * 자유 입력이 무의미한 세 상황에서만 입력바를 막는다 — [ChatEntry.AllDone](대화를 열지
         * 않는다), 쪼갤 대상을 위 카드에서 골라야 하는 단계(Split + 대상 미확정 + 후보 존재), 그리고
         * 저장을 마친 온보딩(홈 CTA로 끝난다 — 새 대화를 시작할 자리가 아니다).
         */
        val inputEnabled: Boolean
            get() = entry != ChatEntry.AllDone &&
                !(mode == ChatMode.Split && splitTarget == null && pickTargets.isNotEmpty()) &&
                !(onboarding && committed)

        /** The values a card commits with — the user's detail draft if any, else the AI card's own values. */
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
         * Sheet entered(오픈당 1회). 진입 우선순위 `onboarding` > [itemId] > [startMode] — 서로 다른
         * 진입 계약이라 겹쳐 실행하면 세그먼트가 두 벌로 갈라진다; 전부 없으면 오늘 배정 개수로
         * 자동 판정. 처리: [ChatViewModel.onEnter].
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

        /** 다시 정리하기 / 다시 작성하기 / 더 쪼개기 — re-run this mode's AI call. */
        data object Regenerate : Intent

        data class ToggleSplitPick(val id: String) : Intent

        /**
         * Split-pick [세분화하기] — 선택 항목을 컨텍스트로 마운트하고 decompose 시작.
         * `addSplitTarget` 없음: 이미 Room에 있는 task라 다시 add하면 중복 저장이다.
         */
        data object ConfirmSplitPick : Intent

        /** Split-pick [아직 없어] — 쪼개기 스킵. 온보딩에선 무시된다(온보딩은 쪼개기 1회 필수). */
        data object DeclineSplit : Intent

        data object GoHome : Intent

        /**
         * 시트가 닫혔다(호스트 컴포지션 종료) — 상태를 바꾸지 않고 **끝나지 않은 쪼개기**만 기록한다.
         * 설정 변경으로 인한 재생성은 닫힘이 아니고, 프로세스 데스는 이 신호 없이 사라진다.
         */
        data object SheetClosed : Intent

        data object Commit : Intent

        data class ThumbsUp(val id: String) : Intent

        /** 👎 tapped — open the report modal. */
        data class ReportMessage(val id: String) : Intent

        /**
         * Report modal 제출 — [typeIndex]는 [com.untangle.feature.chat.domain.model.ReportType] 선언
         * 순서와 인덱스 정렬, [detailText]는 선택 입력(blank → null).
         */
        data class SubmitReport(val typeIndex: Int, val detailText: String?) : Intent

        data object DismissReport : Intent
    }

    /**
     * Reducer events — the "already happened" facts [ChatViewModel.reduce] turns into the next
     * [State]; every transition is applied only through `dispatch`. Names are past-tense facts,
     * not commands.
     */
    sealed interface Event : BaseContract.ReducerEvent {

        /**
         * 진입 분기 판정 결과 — 진입 직후와 저장/스킵 직후가 **같은 경로**로 들어와 안내가 한
         * 벌이다. 조회는 순수하지 않으므로(Room) ViewModel이 미리 끝내고 결과만 실어 보낸다.
         */
        data class EntryResolved(
            val entry: ChatEntry,
            val candidates: List<SavedTodo>,
            val pickLimit: Int,
        ) : Event

        data class ModeSelected(val mode: ChatMode) : Event

        /**
         * 저장 뒤 다시 잰 오늘 픽 상한 — 대화를 끊지 않고 [State.pickLimit]만 갱신한다(같은 세션의
         * 다음 쏟아내기가 방금 저장한 만큼 줄어든 자리 수를 본다). 판정 전체를 다시 돌리는
         * [EntryResolved]와 달리 안내 턴을 붙이지 않는다.
         */
        data class PickLimitRefreshed(val pickLimit: Int) : Event

        /**
         * Split 대상 마운트 — 컨텍스트 진입·split-pick 확정 공용(이벤트를 나누면 동일한 fresh-State
         * 재구성이 두 벌로 갈라진다). [echoTitle]: split-pick은 대화 중에 **고른 답**이라 제목을 유저
         * 말풍선으로 남겨야 반응이 보이고(정본 418:22293), 컨텍스트 진입은 진입 파라미터라 echo 없음.
         */
        data class ContextEntered(
            val id: String,
            val title: String,
            val echoTitle: Boolean = false,
        ) : Event

        data class SplitTargetCreated(val id: String, val title: String) : Event

        /**
         * Write-first 쪼개기 대상이 정원에 막혀 **저장되지 않았다** — 적은 제목은 echo로 남기고
         * 대화를 대상 없는 idle로 되돌린다(뒤이어 오는 재판정이 다음 안내를 붙인다).
         */
        data class SplitTargetRejected(val title: String) : Event

        data class TurnSubmitted(val text: String) : Event

        data class SplitContinued(val text: String) : Event

        data class CardToggled(val id: String) : Event

        /**
         * 온보딩 챗이 열렸다 — 첫 진입·재진입·프로세스 데스 복원이 모두 오는 **단일 순수 재구성**
         * 경로(조회할 stage가 없어 파라미터도 없다; 강제는 최초 1회 세션이라 셋이 같은 결과가 맞다).
         */
        data object OnboardingStarted : Event

        data class SplitPickToggled(val id: String) : Event

        /**
         * [아직 없어](일반 챗 전용) — decline echo까지만 남기고 대화를 끝맺지 않는다: 다음 안내는
         * 곧이어 오는 [EntryResolved] 재판정이 붙인다.
         */
        data object SplitSkipped : Event

        data class CardDetailOpened(val id: String) : Event

        data object CardDetailClosed : Event

        data class CardDraftUpdated(val id: String, val draft: CardDraft) : Event

        data class ThumbsUpToggled(val id: String) : Event

        data class ReportOpened(val id: String) : Event

        data object ReportClosed : Event

        /** 서버가 **접수한** 신고 — [State.reportedIds]에 마킹(실패한 제출은 dispatch 없음 = 재시도 가능). */
        data class ReportSubmitted(val id: String) : Event

        /**
         * 대화를 인사 한 줄만 남기고 처음부터 세운다 — 매 진입(`onEnter`)의 첫 걸음. 이것만으로는
         * 아무 선택지도 그려지지 않고, 뒤이어 [EntryResolved]가 그 상황의 안내를 얹는다.
         */
        data object FlowReset : Event

        data object Regenerated : Event

        data object ThinkingStarted : Event

        /** A card-bearing AI result arrived. Split 질문 턴은 [cards]가 비고 [options]만 온다. */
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

        /**
         * 온보딩 분해가 실패했다 — [willRetry]면 인디케이터를 유지한 채 안내만 얹고(자동 재시도가
         * 뒤따른다), 아니면 인디케이터를 내리고 나갈 문([ChatMessage.HomeCta])을 연다.
         */
        data class OnboardingDecomposeFailed(val willRetry: Boolean) : Event

        /**
         * 저장 완료 — post-save 단계로 대화 지속. [savedTasks](BrainDump only)가 저장 행(생성 id,
         * 삽입 순서)을 실어 split-pick 후보가 된다.
         */
        data class Committed(
            val count: Int,
            val title: String?,
            val savedTasks: List<SavedTodo> = emptyList(),
        ) : Event

        data class UserNameChanged(val name: String?) : Event
    }

    /**
     * One-shot effects collected by [com.untangle.feature.chat.ChatSheet]. Chat은 dismiss를 발화하지
     * 않는다(저장=대화 지속, 닫기=host 시트의 스와이프/스크림) — 두 스낵바 효과는 시트 유지.
     */
    sealed interface SideEffect : BaseContract.SideEffect {

        data class ReportDone(val message: UiText) : SideEffect

        data class ShowMessage(val message: UiText) : SideEffect

        /**
         * 온보딩 완주 [홈으로 가기] — "dismiss 미발화" 계약의 **유일한 명시적 예외**: 온보딩
         * 플로우는 스와이프가 아니라 CTA로 끝난다.
         */
        data object NavigateHome : SideEffect
    }
}
