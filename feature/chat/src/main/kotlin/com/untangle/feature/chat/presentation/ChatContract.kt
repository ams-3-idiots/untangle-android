package com.untangle.feature.chat.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.model.Importance
import com.untangle.core.navigation.ChatStartMode
import com.untangle.feature.chat.domain.model.OnboardingProgress
import com.untangle.feature.chat.domain.model.SavedTodo

/**
 * "오늘 할 일"의 정원 (#131 — "오늘 반드시 끝낼 3가지"). BD 확정 카드의 기본 픽 상한이자, #148에서
 * **제품 전역 규칙**으로 승격돼 재방문 진입 분기([ChatEntry])의 기준선이 됐다. 오늘 이미 배정된
 * 만큼을 뺀 값이 그 세션의 실제 상한이다([ChatContract.State.pickLimit]).
 */
internal const val BD_PICK_LIMIT = 3

/**
 * MVI contract for the Chat overlay (product spec v1 §4~7 · Figma 정본 [Chat] flows) — State, Intent
 * and one-shot SideEffect unified in a single file. Stays `internal` (vertical slice); only
 * [com.untangle.feature.chat.ChatSheet] is public.
 *
 * The overlay hosts the four AI modes ([ChatMode]) + the common confirmation card. The AI transcript
 * is a **real backend conversation** [#120]: each mode's result bubble ([assistantText]) and result
 * cards ([resultCards]) come from the AI service (feature `data/`), replacing the old mock scripts;
 * only the fixed prompts (greeting / intro / "쪼개고 싶은 일을 작성해주세요" / 저장 확인 / "더 필요한 일"
 * / 모드 전환) stay scripted. 저장/담기 still persists the result cards as real todos via
 * [ChatViewModel]'s [com.untangle.feature.chat.domain.repository.ChatRepository] [#84]. Per the Figma
 * 정본 the flow **continues in-conversation after saving** — [committed] gates that post-save phase.
 */
internal interface ChatContract {

    /**
     * Immutable snapshot the screen renders from. The visible transcript ([messages]) is the
     * append-only [history] (frozen scrollback) followed by the current mode's [activeSegment]
     * (#9); only the primitives live in the constructor so `StateFlow` re-emits on any change.
     *
     * @param history append-only log of **frozen** non-interactive turns (greeting + past mode
     *   segments' Ai/User/ModeSwitch/ModeChips), accumulated by [ChatContract.Event] reduce via
     *   [freeze]; survives process death (serialized to `SavedStateHandle`, #9). Never holds a live
     *   marker (Typing/Confirmation/WhatNowPick/Feedback/SplitOptions).
     * @param chipEntered the current mode was entered by tapping a mode chip (so its entry echo +
     *   "모드 전환" label show, #9); false for a typed-into BrainDump or a context-entered Split.
     * @param introShown 이 모드의 인트로 버블(`bd_intro`/`ad_intro`/`cv_intro`)이 **이미 히스토리에
     *   얼려져 있다**(#131 후속) — 같은 모드 세션 안에서 새 턴을 이어 붙일 때([Event.TurnSubmitted]
     *   mid-flow 분기) 직전 교환을 [freeze]로 얼리므로, 새 세그먼트가 인트로를 **다시** 붙이면 화면에
     *   인트로가 두 번 보인다. true면 [activeSegment]가 인트로 add를 건너뛴다. 새 세션을 여는
     *   fresh-State 분기(모드 선택·저장 후 새 대화·리셋·온보딩 재구성·다시 작성하기)는 기본값
     *   false를 유지한다 — 그쪽은 인트로 재노출이 맞다.
     * @param turnSeq **AI 턴 시퀀스** (#131 후속) — 결과 버블/피드백 마커의 턴 스코프 키. [resultId]가
     *   `"bd_result#<turnSeq>"`처럼 붙여 쓰므로 [thumbsUpIds]·[reportTargetId]가 턴을 구분한다(예전엔
     *   모드별 고정 문자열이라 새 턴이 직전 턴의 👍를 물려받았다). 규칙: **새 AI 턴을 시작하는 reduce
     *   분기에서만 +1**([Event.TurnSubmitted] 3분기·[Event.SplitContinued]·[Event.ContextEntered]·
     *   [Event.SplitTargetCreated]·[Event.Regenerated]) — 턴 진행 중(reveal·체크·저장)에는 불변이라
     *   👍 상태가 유지된다. 모드 전환·스킵 같은 fresh-State 분기는 **승계만**(리셋하면 그 모드로
     *   되돌아왔을 때 id가 재사용된다). 대화를 처음부터 세우는 [Event.FlowReset]·
     *   [Event.OnboardingStarted]만 0으로 리셋한다 — 두 분기는 [thumbsUpIds]도 비우므로 재사용될
     *   id에 딸린 유령 상태가 없다.
     * @param mode active AI mode (or [ChatMode.None] = idle: only the greeting history is shown).
     * @param splitTarget confirmed Split (§5) target task title; null = prompt the user to write the
     *   task to split (write-first, #117 — no existing-todo picker).
     * @param splitTargetId id (UUID string, #95) of the confirmed Split target todo — the `parentId`
     *   committed subtasks are filed under; null until a target is created/confirmed.
     * @param fromContext Split entered via `ChatRoute.itemId` (context target mounted, write prompt
     *   skipped — §5 (b)). Distinguishes an auto-mounted target from a chip-entered write.
     * @param userText the user's submitted turn (dump/sentence/situation) for BD/AD/CV; null until
     *   submitted (also drives the input-awaiting guard in [ChatViewModel]).
     * @param thinking whether the typing indicator is shown (a real AI call is in flight).
     * @param resultVisible whether the result (confirmation card / WhatNow pick) is shown.
     * @param assistantText the AI's result-bubble copy for the current turn [#120] (from the service;
     *   null while awaiting/thinking). The fixed intro/prompt bubbles are scripted, not this.
     * @param resultCards the AI-produced result cards for the current turn [#120] (BrainDump
     *   candidates / QuickAdd single card / Split ordered steps). Empty until a result arrives.
     * @param splitOptions Split **question-turn** reply chips [#120] (the AI asked a clarifying
     *   question — items==null); empty on a decompose turn. Tapping one continues the decompose.
     * @param whatNowRec the WhatNow "지금 할 일" recommendation [#120] (from the suggest call); null
     *   until revealed.
     * @param aiSessionId the server AI session id for the current flow [#120] — the decompose session
     *   to continue, kept across a 더 쪼개기. Also the correlation id a report is submitted with
     *   (#134): the backend resolves it and rejects anything else with `404 ai session not found`.
     * @param onboarding this sheet run is the forced onboarding chat (#131 — entered via
     *   `ChatSheet(onboarding = true)`); gates the onboarding-only turns (onb_done + 홈 CTA), the
     *   split-skip guard and the prefs progress writes. Preserved by every fresh-State reduce branch
     *   (like [userName], #129 규율).
     * @param checkedCardIds BrainDump confirmation cards the user **checked** (#131 — default =
     *   none checked, 최대 [BD_PICK_LIMIT]개; QuickAdd/Split cards have no checkbox and are always
     *   saved — see [isChecked]).
     * @param pickLimitHit the user tried to check a [BD_PICK_LIMIT]+1-th BrainDump card (#131) —
     *   renders the in-card limit caption (no snackbar); cleared on any successful toggle / new turn.
     * @param savedTasks the todos saved by the latest BrainDump commit (#131, insertion order —
     *   [ChatContract.Event.Committed]). Also seeded by an onboarding resume
     *   ([OnboardingProgress.TasksSaved]). 온보딩 진행 기록·저장 후 단계 판별용이며, 쪼개기 선택
     *   카드가 **렌더하는** 목록은 [pickTargets]다 (#148 — 저장 직후엔 둘의 값이 같다).
     * @param splitPickId the single selected split-pick candidate id (#131); null = none selected
     *   ([Intent.ConfirmSplitPick] disabled).
     * @param cardDrafts per-card detail edits (§0.4 수정) keyed by card id — title + memo + importance
     *   + estimate; the committed values are [effectiveDraft] (draft ?: AI card values). 카드 id는
     *   **턴 스코프**([cardId], #131 후속)라 직전 턴의 편집값이 새 턴의 같은 인덱스 카드에 붙을 수
     *   없고, 새 턴을 시작하는 분기에서 맵 자체도 비운다(누적 방지).
     * @param detailCardId the confirmation card whose edit sheet is open (연필 수정); null when none.
     *   새 턴이 시작되면 그 카드가 사라지므로 함께 null로 정리한다(#131 후속).
     * @param committed the result was saved to Room; the flow now shows the post-save turns and the
     *   card is read-only (no double-save).
     * @param savedCount how many cards were saved (BrainDump/Split subtask count — post-save copy).
     * @param savedTitle the saved task's title (QuickAdd) or the Split target's title — post-save copy.
     * @param thumbsUpIds AI message ids the user thumbed up [#91] (👍 toggle, visual only) — 결과
     *   버블은 턴 스코프 id라 턴마다 별개 항목이 된다([turnSeq], #131 후속).
     * @param reportedIds AI message ids whose report was **successfully submitted** [#134] — drives the
     *   👎 완료 표시 (검정 bold). Only a server-accepted submit marks an id (a failed submit leaves the
     *   row untouched so the user can retry); re-reporting an already-marked message stays allowed.
     * @param reportTargetId the AI message id whose report modal is open (👎 tapped) [#91]; non-null
     *   renders [com.untangle.core.ui.component.UntangleReportSheet] in `ChatScreen`, null = closed.
     * @param userName 온보딩에서 저장된 사용자 이름 (#129 인사말 개인화); null/blank = 미설정 →
     *   기존 인사 카피 그대로. 인사 버블은 렌더 시점에 이 값으로 카피만 치환한다(히스토리 시드 불변).
     * @param entry 이 세션이 어떤 상황으로 열렸는지 (#148) — 오늘 배정 개수로 판정된 진입 분기
     *   ([ChatEntry], [Event.EntryResolved]가 세팅). 저장/스킵으로 한 단계가 끝나면 같은 경로로
     *   다시 판정돼 갱신된다. 기본값 [ChatEntry.Standard] = 정책이 개입하지 않는 진입(온보딩·
     *   컨텍스트·`startMode`)이자 판정 도착 전의 자리.
     * @param pickLimit 이 세션에서 BD 확정 카드가 허용하는 픽 개수 (#148) = [BD_PICK_LIMIT] − 오늘
     *   이미 배정된 수(1..3으로 클램프). 남은 자리가 2개면 카드에서도 2개까지만 고를 수 있어
     *   "오늘 3개"라는 정원이 대화 어디서 시작하든 같은 뜻을 갖는다.
     * @param pickTargets 쪼개기 **대상 선택 카드**([ChatMessage.SplitPick])가 렌더하는 후보 목록
     *   (#148). 두 출처가 같은 자리에 들어온다 — 진입 판정이 실은 오늘의 미완료 할 일
     *   ([Event.EntryResolved]), BD 저장 직후엔 방금 저장한 항목들([Event.Committed]). 카드 입장에선
     *   "지금 고를 수 있는 것들"이라는 한 가지 의미라 필드를 나누지 않는다.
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

        /** The visible transcript: the append-only frozen [history] + the current mode's [activeSegment] (#9). */
        val messages: List<ChatMessage> get() = history + activeSegment(this)

        /** The confirmation cards for the current mode — the AI's result cards [#120]. */
        val visibleCards: List<SuggestionCard> get() = resultCards

        /**
         * Whether a confirmation card is currently checked. Only BrainDump cards carry a checkbox
         * (#131 — default **unchecked**, opt-in picks); every other mode's cards are always saved,
         * so they read as checked here — [ChatViewModel.onCommit]'s isChecked filter runs for all
         * card modes and must never drop a QuickAdd/Split/WhatNow card (핵심 회귀 방지).
         */
        fun isChecked(id: String): Boolean =
            if (mode == ChatMode.BrainDump) id in checkedCardIds else true

        /** Number of cards that will be committed by [Intent.Commit] (checked). */
        val commitCount: Int get() = visibleCards.count { isChecked(it.id) }

        /**
         * Whether the BD save CTA ([{n}가지 저장하기]) is enabled (#131): 1..[pickLimit] BrainDump
         * cards checked. 상한이 상수가 아니라 [pickLimit]인 이유는 #148 — 오늘 이미 배정된 만큼
         * 자리가 줄기 때문이다(1개 남아 있으면 이번엔 2개까지).
         */
        val canStartPick: Boolean get() = commitCount in 1..pickLimit

        /**
         * 입력바를 쓸 수 있는가 (#148). 자유 입력이 무의미한 두 상황에서만 막는다 — 오늘 할 일을
         * 다 끝낸 [ChatEntry.AllDone](대화를 열지 않는다), 그리고 쪼갤 대상을 **위 카드에서 골라야**
         * 하는 단계(Split인데 대상 미확정 + 후보가 떠 있음). 그 외에는 항상 열려 있다.
         */
        val inputEnabled: Boolean
            get() = entry != ChatEntry.AllDone &&
                !(mode == ChatMode.Split && splitTarget == null && pickTargets.isNotEmpty())

        /**
         * The values a card commits with — the user's detail draft if any, else the AI card's own
         * values (title + memo + importance + estimate, §0.4 수정, #120).
         */
        fun effectiveDraft(card: SuggestionCard): CardDraft = cardDrafts[card.id]
            ?: CardDraft(
                title = card.title,
                memo = card.memo.orEmpty(),
                importance = card.importance,
                minutes = card.estimateMinutes,
            )

        /** The title a card commits with — the detail draft's title if any, else the AI card's title. */
        fun effectiveTitle(card: SuggestionCard): String = effectiveDraft(card).title
    }

    /**
     * User inputs for the Chat overlay. Chat no longer dismisses itself — the host closes the
     * app-owned sheet on swipe/scrim; 저장 keeps the conversation open (#100).
     */
    sealed interface Intent : BaseContract.Intent {

        /**
         * Sheet entered (fired once by [com.untangle.feature.chat.ChatSheet]); a non-null [itemId]
         * means Split-with-context (§5 (b) — write prompt skipped, target mounted, decompose started).
         * [onboarding] = the forced onboarding chat (#131): the stage is re-queried from prefs+Room
         * ([ChatRepository.onboardingProgress]) instead of a [Event.FlowReset].
         *
         * [startMode] (#141) = 열자마자 진입할 플로우(Revisit의 [오늘 할 일 정하기]). null이면 오늘
         * 배정 개수로 대화가 자동 결정된다(#148 — [Event.EntryResolved]). 지정 시 그 판정을
         * [ChatEntry.Standard]로 눌러 두고 **모드 칩을 탭한 것과 같은** [Event.ModeSelected]를
         * 그대로 태운다 — 별도 스크립트 분기가 아니라 같은 경로라 transcript 형상이 칩 진입과
         * 구별되지 않는다. [onboarding]/[itemId]가 있으면 무시된다(각각 stage 재조회·컨텍스트 진입이
         * 우선 — [com.untangle.feature.chat.presentation.ChatViewModel] 진입 처리 참조).
         */
        data class Enter(
            val itemId: String?,
            val onboarding: Boolean = false,
            val startMode: ChatStartMode? = null,
        ) : Intent

        /** Mode chip tapped: switch to one of the four AI flows (§0.2). */
        data class SelectMode(val mode: ChatMode) : Intent

        /**
         * Input-bar send / option chip tap: starts or advances the current mode's turn (BD/AD/CV
         * dump·sentence·situation, the Split task-to-split write, or a Split decompose continue —
         * a picked option chip sends its label). Inert while a call is in flight or a result is shown.
         */
        data class Send(val text: String) : Intent

        /** Confirmation: toggled a BrainDump card's check (§0.4 확정 UI). */
        data class ToggleCard(val id: String) : Intent

        /** Confirmation: 연필 수정 on a card — open its edit sheet (§0.4 수정). */
        data class OpenCardDetail(val id: String) : Intent

        /** Confirmation: the card edit sheet was dismissed. */
        data object CloseCardDetail : Intent

        /** Confirmation: a card's edit draft changed (title/memo/importance/estimate — committed values). */
        data class UpdateCardDraft(
            val id: String,
            val title: String,
            val memo: String,
            val importance: Importance,
            val minutes: Int?,
        ) : Intent

        /** Result: 다시 정리하기 / 다시 작성하기 / 더 쪼개기 — re-run this mode's AI call. */
        data object Regenerate : Intent

        /** Split-pick card (#131): a saved-task row was tapped — single select (same id = deselect). */
        data class ToggleSplitPick(val id: String) : Intent

        /**
         * Split-pick card (#131): [세분화하기] — mount the selected saved task as the Split
         * context target and start the decompose (**no** `addSplitTarget`: the task is already in
         * Room; re-adding would duplicate it).
         */
        data object ConfirmSplitPick : Intent

        /**
         * Split-pick card (#131): [아직 없어] — skip splitting and return to the "더 필요한 일"
         * re-picker. Ignored during onboarding (the onboarding flow requires one split).
         */
        data object DeclineSplit : Intent

        /** Onboarding done card (#131): [홈으로 가기] — ask the host to close the sheet. */
        data object GoHome : Intent

        /** Result: [저장하기] — persist the result cards as real todos, then continue in-conversation. */
        data object Commit : Intent

        /** Feedback: 👍 tapped on an AI message ([id]) — toggle the thumbs-up visual state [#91]. */
        data class ThumbsUp(val id: String) : Intent

        /** Feedback: 👎 tapped on an AI message ([id]) — open the report modal for it [#91]. */
        data class ReportMessage(val id: String) : Intent

        /**
         * Report modal 제출 [#91] — [typeIndex] indexes the report reason (aligned with
         * [com.untangle.feature.chat.domain.model.ReportType] order), [detailText] the optional
         * free-text (null when blank). Submits to the server and closes the modal.
         */
        data class SubmitReport(val typeIndex: Int, val detailText: String?) : Intent

        /** Report modal dismissed without submitting (스와이프/스크림/취소) [#91]. */
        data object DismissReport : Intent
    }

    /**
     * Reducer events — the "already happened" facts [ChatViewModel.reduce] turns into the next
     * [State]. Every state transition is declared here and applied only through `dispatch`; nothing
     * else mutates `uiState`. Names are past-tense facts, not commands.
     */
    sealed interface Event : BaseContract.ReducerEvent {

        /**
         * 오늘 배정 개수를 읽어 이 세션의 진입 분기가 정해졌다 (#148) — 진입 직후와 저장/스킵으로
         * 한 단계가 끝났을 때 **같은 경로**로 들어온다(그래서 "다음 안내"가 진입 안내와 한 벌이다).
         *
         * 리듀서는 현재 세그먼트를 얼린 뒤 [entry]가 정의하는 안내 턴([entryTurns])을 붙이고 그
         * 상황의 모드로 갈아탄다. 조회 자체는 순수하지 않으므로(prefs/Room) ViewModel이 미리 끝내고
         * 결과만 실어 보낸다.
         *
         * @param entry 판정된 진입 분기.
         * @param candidates 쪼개기 대상 후보(오늘의 미완료 할 일) → [State.pickTargets].
         * @param pickLimit 이 세션의 BD 픽 상한 → [State.pickLimit].
         */
        data class EntryResolved(
            val entry: ChatEntry,
            val candidates: List<SavedTodo>,
            val pickLimit: Int,
        ) : Event

        /** A mode chip was selected (or reset to [ChatMode.None]) — restarts that mode's flow. */
        data class ModeSelected(val mode: ChatMode) : Event

        /**
         * The sheet was entered with a context id → Split with the target ([id]/[title]) mounted
         * (§5 (b)).
         *
         * [echoTitle] (#131 후속) = 고른 할 일 제목을 **유저 말풍선으로 히스토리에 남긴다**. 같은
         * 이벤트를 두 경로가 쓰기 때문에 플래그로 구분한다(별도 이벤트를 신설하면 동일한
         * fresh-State 재구성이 두 벌로 갈라진다): split-pick 카드 [세분화하기]는 사용자가 대화 중에
         * **고른 답**이라 echo가 있어야 반응이 보이고(디자인 정본 418:22293), todo 화면에서
         * `ChatRoute.itemId`로 들어오는 컨텍스트 진입은 대화 턴이 아니라 진입 파라미터라 echo가 없다.
         */
        data class ContextEntered(
            val id: String,
            val title: String,
            val echoTitle: Boolean = false,
        ) : Event

        /** The chip-entered Split target was written by the user and persisted (§5 · #117 write-first). */
        data class SplitTargetCreated(val id: String, val title: String) : Event

        /** An input-bar turn (dump/sentence/situation) was submitted for BD/AD/CV (§4·§6·§7). */
        data class TurnSubmitted(val text: String) : Event

        /** A Split decompose was continued by the user ([text] = picked option / typed answer / 더 잘게). */
        data class SplitContinued(val text: String) : Event

        /** A BrainDump card's check was toggled (§0.4 확정 UI; #131 — capped at [BD_PICK_LIMIT]). */
        data class CardToggled(val id: String) : Event

        /**
         * The onboarding chat was entered and its stage resolved (#131) — rebuilds the transcript
         * from [progress] (NotStarted → onboarding greeting + BD flow; TasksSaved → resume at the
         * split question). The single onboarding reconstruction path (fresh open / re-open /
         * process death all land here).
         */
        data class OnboardingStarted(val progress: OnboardingProgress) : Event

        /** A split-pick candidate row was toggled (#131) — single select (same id = deselect). */
        data class SplitPickToggled(val id: String) : Event

        /**
         * The user declined to split ([아직 없어], non-onboarding only, #131) — freeze the committed
         * segment and echo the decline. 여기서 대화를 끝맺지 않는다 (#148): 다음 안내는 곧이어
         * 오는 [EntryResolved] 재판정이 붙인다(진입과 같은 코드 경로).
         */
        data object SplitSkipped : Event

        /** A card's edit sheet was opened (§0.4 수정). */
        data class CardDetailOpened(val id: String) : Event

        /** The card edit sheet was closed. */
        data object CardDetailClosed : Event

        /** A card's edit draft was updated (§0.4 수정) — the committed values. */
        data class CardDraftUpdated(val id: String, val draft: CardDraft) : Event

        /** An AI message's 👍 was toggled (added/removed from [State.thumbsUpIds]) [#91]. */
        data class ThumbsUpToggled(val id: String) : Event

        /** The report modal was opened for AI message [id] (👎 tapped) [#91]. */
        data class ReportOpened(val id: String) : Event

        /** The report modal was closed (submitted or dismissed) [#91]. */
        data object ReportClosed : Event

        /**
         * A report for AI message [id] was **accepted by the server** [#134] — adds it to
         * [State.reportedIds] so the 👎 renders its 완료 표시. A failed submit dispatches nothing.
         */
        data class ReportSubmitted(val id: String) : Event

        /**
         * 대화를 인사 한 줄만 남기고 처음부터 세운다 — 매 진입(`onEnter`)의 첫 걸음. 뒤이어
         * [EntryResolved]가 그 상황의 안내를 얹는다 (#148 — 4모드 칩 picker는 은퇴했으므로 이
         * 이벤트만으로는 아무 선택지도 그려지지 않는다).
         */
        data object FlowReset : Event

        /** The result was cleared to re-run the current mode (다시 정리/작성/쪼개기). */
        data object Regenerated : Event

        /** The typing indicator was shown — a real AI call is in flight (clears any prior result). */
        data object ThinkingStarted : Event

        /**
         * A card-bearing AI result arrived [#120] — [assistantText] bubble + [cards] confirmation +
         * (Split question turn) [options] chips. Used by BrainDump / QuickAdd / Split.
         */
        data class AiCardsRevealed(
            val assistantText: String,
            val cards: List<SuggestionCard>,
            val options: List<String>,
            val sessionId: String?,
        ) : Event

        /** The WhatNow recommendation arrived [#120] — [assistantText] bubble + the [rec] pick card. */
        data class WhatNowRevealed(
            val assistantText: String,
            val rec: WhatNowRecommendation,
            val sessionId: String?,
        ) : Event

        /** The AI call failed [#120] — drop the typing indicator so the user can retry. */
        data object AiFailed : Event

        /**
         * The result cards were persisted — the flow continues in the post-save phase (§ 정본).
         * [savedTasks] (#131, BrainDump only) carries the saved rows (insertion order, with their
         * generated ids) so the split-pick card can offer them as candidates.
         */
        data class Committed(
            val count: Int,
            val title: String?,
            val savedTasks: List<SavedTodo> = emptyList(),
        ) : Event

        /** datastore SSOT의 사용자 이름이 방출/변경됐다 (#129) — 인사말 렌더 카피에 반영. */
        data class UserNameChanged(val name: String?) : Event
    }

    /**
     * One-shot effects collected once by [com.untangle.feature.chat.ChatSheet]. Chat is a navigation
     * leaf — it carries **no** NavKey and never references another feature. It never emits a dismiss:
     * 저장 keeps the conversation open (state-driven, #100) and the host closes the app-owned sheet on
     * swipe/scrim (#117). Both remaining effects surface a snackbar via the host **without** dismissing.
     */
    sealed interface SideEffect : BaseContract.SideEffect {

        /**
         * A report finished submitting [#91] — the host shows [message] on the app snackbar
         * (success or failure). The modal already closed via state ([Event.ReportClosed]); the
         * conversation stays open.
         */
        data class ReportDone(val message: String) : SideEffect

        /**
         * A general one-shot notice [#120] — an AI call failed and the host shows [message] on the
         * app snackbar (the conversation stays open so the user can retry).
         */
        data class ShowMessage(val message: String) : SideEffect

        /**
         * 온보딩 완주 [홈으로 가기] (#131) — the host closes the sheet (`ChatSheet` routes it to
         * `onDismiss`). This is the **only, explicit onboarding exception** to the "chat never
         * emits a dismiss" contract (#117 — 저장=대화 지속, 닫기=스와이프/스크림): the onboarding
         * flow ends on a CTA, not a swipe, so chat asks the host to close exactly once here.
         */
        data object NavigateHome : SideEffect
    }
}
