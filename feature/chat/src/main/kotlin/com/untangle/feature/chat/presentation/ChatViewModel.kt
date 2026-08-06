package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiOutcome
import com.untangle.core.analytics.tti.TtiStage
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.model.Importance
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.core.navigation.ChatStartMode
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.R
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject

/** SavedStateHandle key for the frozen transcript scrollback (process-death survival). */
private const val KEY_HISTORY = "chat_history"

/** 온보딩 분해 실패 시 자동 재시도 횟수 — 일반 챗은 0(스낵바 + 사용자 재전송). */
private const val ONBOARDING_DECOMPOSE_RETRIES = 1

/**
 * SavedStateHandle key marking an onboarding-chat run — written by `Enter(onboarding = true)` so a
 * process-death VM recreation can re-seed the onboarding transcript(stage 재조회가 아니라 **순수
 * 시드 재구성**).
 *
 * 이 플래그가 없으면 새로운 락이 생긴다: 진입 시 기록하는 완료 플래그가 착지하기 전에 프로세스가
 * 죽으면 게이트는 여전히 시트를 강제하는데, [com.untangle.feature.chat.ChatSheet]의
 * `rememberSaveable initialized` 가드는 복원되어 `Enter`를 다시 쏘지 않는다 → 온보딩 시드가 없는
 * dismiss 불가 시트만 남는다.
 */
private const val KEY_ONBOARDING = "chat.onboarding"

/**
 * SavedStateHandle key for the AI turn sequence — 함께 저장해 프로세스 데스 복원이 **fresh** 결과
 * id를 이어 발급하게 한다: 복원된 스크롤백엔 죽기 전 `"bd_result#n"` 버블이 남아 있어, 카운터를
 * 0부터 다시 세면 새 턴이 그 id를 재사용한다(신고가 두 줄을 대상으로 지목).
 */
private const val KEY_TURN_SEQ = "chat.turn_seq"

/**
 * VM (재)생성 시 frozen scrollback 복원 — fresh open·decode 실패는 인사 시드(빈 화면 금지). Live
 * 세그먼트는 의도적으로 미영속이라 프로세스 데스는 스크롤백만 남기고 진행 중이던 턴을 리셋한다.
 * 온보딩 세션은 JSON을 읽지 않는다 — 항상 [ChatContract.Event.OnboardingStarted]가 순수 재구성.
 */
private fun restoreInitialHistory(handle: SavedStateHandle): List<ChatMessage> {
    if (handle.get<Boolean>(KEY_ONBOARDING) == true) return onboardingGreetingHistory()
    val restored = handle.get<String>(KEY_HISTORY)?.let { json ->
        runCatching { Json.decodeFromString<List<ChatMessage>>(json) }.getOrNull()
    }
    return restored?.takeIf { it.isNotEmpty() } ?: greetingHistory()
}

/**
 * TTI trace 이름 — **이 슬라이스가 소유한다**(중앙 enum 없음): 추적 단위는 이 피처의 AI 턴이다.
 *
 * 측정 구간 "chat AI 턴 TTI" = 사용자 입력이 AI 턴을 시작한 순간 → 결과가 상태로 반영되어 다시 입력
 * 가능해진 순간. 실제 픽셀 draw가 아니라 **ViewModel 상태 방출** 기준이다(차이는 한 프레임 수준).
 *
 * 쪼개기의 분리 축은 **요청 종류**(`startDecompose`/`continueDecompose`)다 — 이름은 추적을 **열 때**
 * 정해져야 하므로(Firebase `Trace` 이름은 생성 시 고정) 응답 모양(되묻는 질문이냐 단계 목록이냐)은
 * 축이 될 수 없다. 둘은 강하게 상관하지만 동치는 아니다.
 */
private object ChatTti {
    const val BRAIN_DUMP = "chat:brain_dump"

    // 도달 경로 없음 — 진입 정책이 오늘 배정 개수로 대화를 정하면서 4모드 칩이 은퇴했고, QuickAdd·
    // WhatNow로 들어갈 방법이 남아 있지 않다. 콘솔에서 이 두 지표는 영원히 비어 있다(핸들러·서버
    // API는 살아 있어, 진입점이 돌아오면 계측도 그대로 발화한다).
    const val QUICK_ADD = "chat:quick_add"
    const val WHAT_NOW = "chat:what_now"

    const val SPLIT_START = "chat:split_start"
    const val SPLIT_CONTINUE = "chat:split_continue"
}

/**
 * Chat MVI ViewModel. Transcript는 **append-only**: frozen scrollback이 [ChatContract.State.history]
 * 에 살고, 새 세그먼트가 시작될 때마다 [freeze]로 얼려 append하며 [SavedStateHandle]로 프로세스
 * 데스를 살아남는다. AI 결과는 모드/`thinking` 가드가 유지될 때만 반영([reveal]). 오버레이 VM은
 * 시트 open/close를 넘어 살아남으므로 [onEnter]가 매 오픈 리셋한다(가드는 ChatSheet).
 */
@HiltViewModel
internal class ChatViewModel @Inject constructor(
    private val repository: ChatRepository,
    private val reportRepository: ReportRepository,
    private val analyticsHelper: AnalyticsHelper,
    private val tti: TtiTracker,
    private val savedStateHandle: SavedStateHandle,
) : BaseViewModel<ChatContract.State, ChatContract.Intent, ChatContract.Event, ChatContract.SideEffect>(
    ChatContract.State(
        history = restoreInitialHistory(savedStateHandle),
        turnSeq = savedStateHandle.get<Int>(KEY_TURN_SEQ) ?: 0,
    ),
) {

    /**
     * 계측 원장 — [ChatContract.State] 밖에 둔다: `reduce`는 순수해야 하고, 시각·UUID는 순수하지 않다.
     * 화면이 읽지 않는 값이라 프로세스 데스에도 저장하지 않는다(복원되면 옛 시각으로 잰 구간이 나온다).
     *
     * 시계는 [System.nanoTime] — 벽시계는 시각 보정·타임존 변경에 점프하고, `SystemClock`은 JVM 유닛
     * 테스트에서 not-mocked로 던진다. 절대 시각이 아니라 구간 길이만 재므로 단조성만 있으면 된다.
     */
    private var turnPromptAt: Long = nowMs()
    private var splitStartedAt: Long? = null
    private var splitTaskId: String? = null

    /**
     * 이 쪼개기에서 지금까지 **뜬** 질문 수 = 화면에 있는 질문의 번호. 질문 이벤트와 답변 이벤트가 이
     * 한 값을 함께 읽어 `(task_id, question_index)`로 1:1 조인된다 — 답한 횟수를 따로 세면 [다시
     * 쪼개기]가 낀 대화에서 두 축이 어긋나 같은 번호가 두 질문을 가리킨다.
     */
    private var splitQuestionsShown: Int = 0
    private var splitRegenerated: Boolean = false
    private var onboardingStartedAt: Long? = null
    private var onboardingSavedCount: Int = 0

    /**
     * 할 일을 만드는 write는 한 번에 하나 — 저장 CTA·전송 버튼에 디바운스가 없고
     * [ChatContract.State.committed]·`splitTarget`은 write가 **반환된 뒤에야** 서므로 상태만으로는
     * 더블탭을 막을 수 없다(같은 항목이 두 벌 쓰이고 생성 계측도 두 배로 나간다).
     */
    private var writeInFlight = false

    /**
     * 복원된 일반 세션의 진입 재판정(아래 init) — **온보딩 진입이 확정되면 취소한다**. 판정은
     * `homeSnapshot()`(DB 읽기)을 기다렸다 `EntryResolved`를 쏘는데, 그 사이에 도착한
     * `Enter(onboarding = true)`가 세운 시드를 늦게 도착한 판정이 덮어 온보딩 시트에 재방문 안내가
     * 뜬다(오늘 1개면 "2개를 더 골라볼까요?" + 칩). 정원 폴백의 재판정은 다른 호출부라 무관하다.
     */
    private var entryRestoreJob: Job? = null

    init {
        // 후보 노출은 화면에 실제로 떴을 때만 센다 — 상태 전이(false→true) 한 지점에서 잡으면
        // 진입 판정·칩 탭·저장 직후 어느 경로로 떠도 한 번씩 정확히 기록된다.
        viewModelScope.launch {
            var wasVisible = false
            uiState.collect { state ->
                val visible = state.splitPickVisible
                if (visible && !wasVisible) logCandidateExposure(state)
                wasVisible = visible
            }
        }

        // Frozen scrollback 영속 — live 세그먼트는 파생이라 저장하지 않는다.
        viewModelScope.launch {
            uiState.map { it.history }.distinctUntilChanged().collect { history ->
                savedStateHandle[KEY_HISTORY] = Json.encodeToString(history)
            }
        }

        // 턴 시퀀스도 함께 저장 — 복원된 스크롤백의 결과 id와 겹치지 않게 이어서 발급한다.
        viewModelScope.launch {
            uiState.map { it.turnSeq }.distinctUntilChanged().collect { turnSeq ->
                savedStateHandle[KEY_TURN_SEQ] = turnSeq
            }
        }

        // 사용자 이름은 datastore가 SSOT — 관찰만으로 반영하고 인사 버블은 렌더 시점에 카피만 치환한다.
        viewModelScope.launch {
            repository.observeUserName().collect { name ->
                dispatch(ChatContract.Event.UserNameChanged(name))
            }
        }

        // 프로세스 데스 후 재생성: ChatSheet의 rememberSaveable 가드가 Enter를 재발화하지 않으므로
        // 기록된 플래그로 같은 온보딩 재구성을 다시 태운다(JSON 복원 없이 순수 시드 단일 경로).
        if (savedStateHandle.get<Boolean>(KEY_ONBOARDING) == true) {
            enterOnboarding()
        } else if (savedStateHandle.get<String>(KEY_HISTORY) != null) {
            // 복원된 일반 세션 — 같은 이유로 Enter가 오지 않아 [onEnter]의 진입 판정도 함께 유실된다.
            // 여기서 다시 세우지 않으면 `entry`/`pickLimit`/`pickTargets`가 기본값(정책 미개입·상한 3·
            // 입력바 열림)으로 돌아가 정원이 찬 날에도 세 개를 더 담을 수 있다.
            entryRestoreJob = viewModelScope.launch { resolveEntry() }
        }
    }

    override fun handleIntent(intent: ChatContract.Intent) {
        when (intent) {
            is ChatContract.Intent.Enter -> onEnter(intent.itemId, intent.onboarding, intent.startMode)

            is ChatContract.Intent.SelectMode ->
                dispatch(ChatContract.Event.ModeSelected(intent.mode))

            is ChatContract.Intent.Send -> onSend(intent.text)

            is ChatContract.Intent.ToggleCard ->
                dispatch(ChatContract.Event.CardToggled(intent.id))

            is ChatContract.Intent.OpenCardDetail ->
                dispatch(ChatContract.Event.CardDetailOpened(intent.id))

            ChatContract.Intent.CloseCardDetail ->
                dispatch(ChatContract.Event.CardDetailClosed)

            is ChatContract.Intent.UpdateCardDraft ->
                dispatch(
                    ChatContract.Event.CardDraftUpdated(
                        id = intent.id,
                        draft = CardDraft(intent.title, intent.memo, intent.importance, intent.minutes),
                    ),
                )

            ChatContract.Intent.Regenerate -> onRegenerate()

            is ChatContract.Intent.ToggleSplitPick ->
                dispatch(ChatContract.Event.SplitPickToggled(intent.id))

            ChatContract.Intent.ConfirmSplitPick -> onConfirmSplitPick()

            ChatContract.Intent.DeclineSplit -> onDeclineSplit()

            ChatContract.Intent.GoHome -> onGoHome()

            ChatContract.Intent.SheetClosed -> onSheetClosed()

            is ChatContract.Intent.ThumbsUp -> onThumbsUp(intent.id)

            is ChatContract.Intent.ReportMessage ->
                dispatch(ChatContract.Event.ReportOpened(intent.id))

            is ChatContract.Intent.SubmitReport -> onSubmitReport(intent.typeIndex, intent.detailText)

            ChatContract.Intent.DismissReport ->
                dispatch(ChatContract.Event.ReportClosed)

            ChatContract.Intent.Commit -> onCommit()
        }
    }

    override fun reduce(state: ChatContract.State, event: ChatContract.Event): ChatContract.State =
        when (event) {
            // 세그먼트를 얼리고 상황 안내(entryTurns)를 붙인 뒤 그 상황의 모드로 갈아탄다.
            is ChatContract.Event.EntryResolved -> {
                val frozen = state.freeze()
                val turns = entryTurns(event.entry)
                ChatContract.State(
                    // 프로세스 데스 복원은 이미 그 안내로 끝나는 history를 되살린 뒤 판정을 다시
                    // 세운다 — 그대로 붙이면 같은 버블이 두 번 보인다. 세션 중 재판정(저장·스킵
                    // 직후)은 사이에 유저 턴·결과 카드가 끼어 꼬리가 다르므로 그대로 붙는다.
                    history = if (turns.isNotEmpty() && frozen.takeLast(turns.size) == turns) {
                        frozen
                    } else {
                        frozen + turns
                    },
                    entry = event.entry,
                    pickLimit = event.pickLimit,
                    pickTargets = event.candidates,
                    mode = when (event.entry) {
                        ChatEntry.FreshStart -> ChatMode.BrainDump
                        ChatEntry.SplitOnly -> ChatMode.Split
                        else -> ChatMode.None
                    },
                    chipEntered = false,
                    // BD 인트로는 entryTurns가 아니라 activeSegment가 그리므로 위 꼬리 비교로는
                    // 안 걸린다 — 복원된 스크롤백이 이미 그 턴을 얼려 두고 있으면 다시 그리지 않는다.
                    introShown = frozen.any { it is ChatMessage.Ai && it.id == BD_INTRO_ID },
                    turnSeq = state.turnSeq,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )
            }

            // Fresh-State 재구성의 승계 규율(모든 분기 공통): turnSeq·피드백 세트·userName·
            // onboarding·entry·pickLimit·pickTargets를 반드시 실어 나른다 — 빠뜨리면 이름·온보딩
            // 세션·피드백 표시가 조용히 사라지고 리셋된 카운터는 결과 id를 재발급하며, pickTargets를
            // 날리면 [쪼개기] 칩 경로에서 대상 선택 카드가 빈 채로 열린다. 모드 전환은 AI 턴이
            // 아니라 +1 없음(이어지는 send가 올린다).
            is ChatContract.Event.ModeSelected ->
                ChatContract.State(
                    history = state.freeze(),
                    mode = event.mode,
                    chipEntered = true,
                    turnSeq = state.turnSeq,
                    entry = state.entry,
                    pickLimit = state.pickLimit,
                    pickTargets = state.pickTargets,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )

            is ChatContract.Event.PickLimitRefreshed ->
                state.copy(pickLimit = event.pickLimit)

            is ChatContract.Event.ContextEntered ->
                ChatContract.State(
                    history = state.freeze() + listOfNotNull(
                        ChatMessage.User(event.title).takeIf { event.echoTitle },
                    ),
                    mode = ChatMode.Split,
                    splitTarget = event.title,
                    splitTargetId = event.id,
                    fromContext = true,
                    chipEntered = false,
                    thinking = true,
                    // decompose 호출이 곧바로 뜬다 = 새 AI 턴.
                    turnSeq = state.turnSeq + 1,
                    entry = state.entry,
                    pickLimit = state.pickLimit,
                    pickTargets = state.pickTargets,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )

            // chipEntered = false — 적은 대상은 얼린 user echo로 남겨, 파생 echo가 또 그려지지 않게.
            is ChatContract.Event.SplitTargetCreated ->
                ChatContract.State(
                    history = state.freeze() + ChatMessage.User(event.title),
                    mode = ChatMode.Split,
                    splitTarget = event.title,
                    splitTargetId = event.id,
                    fromContext = false,
                    chipEntered = false,
                    thinking = true,
                    // decompose 호출이 곧바로 뜬다 = 새 AI 턴.
                    turnSeq = state.turnSeq + 1,
                    entry = state.entry,
                    pickLimit = state.pickLimit,
                    pickTargets = state.pickTargets,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )

            // 저장이 없었으므로 대상도 없다 — echo + "저장 안 함" 한 줄만 얼리고 idle로 되돌린다
            // (다음 안내는 뒤이어 오는 재판정이 붙인다).
            is ChatContract.Event.SplitTargetRejected ->
                ChatContract.State(
                    history = state.freeze() +
                        ChatMessage.User(event.title) +
                        ChatMessage.Ai(CAP_REJECT_ID, SPLIT_TARGET_REJECTED_NOTICE),
                    mode = ChatMode.None,
                    chipEntered = false,
                    turnSeq = state.turnSeq,
                    entry = state.entry,
                    pickLimit = state.pickLimit,
                    pickTargets = state.pickTargets,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )

            is ChatContract.Event.TurnSubmitted -> when {
                state.mode == ChatMode.None || state.committed ->
                    ChatContract.State(
                        history = state.freeze(),
                        mode = ChatMode.BrainDump,
                        chipEntered = false,
                        userText = event.text,
                        turnSeq = state.turnSeq + 1,
                        entry = state.entry,
                        pickLimit = state.pickLimit,
                        pickTargets = state.pickTargets,
                        thumbsUpIds = state.thumbsUpIds,
                        reportedIds = state.reportedIds,
                        userName = state.userName,
                        onboarding = state.onboarding,
                    )

                // 같은 모드 세션의 두 번째 이후 턴: 직전 교환을 얼려 위에 남긴다 — copy로 userText만
                // 덮으면 이어지는 ThinkingStarted가 결과를 지워 직전 교환이 통째로 사라진다.
                // chipEntered=false·introShown=true = 프리앰블 재노출 방지(방금 얼린 히스토리에 있다).
                state.userText != null ->
                    ChatContract.State(
                        history = state.freeze(),
                        mode = state.mode,
                        chipEntered = false,
                        introShown = true,
                        userText = event.text,
                        turnSeq = state.turnSeq + 1,
                        entry = state.entry,
                        pickLimit = state.pickLimit,
                        pickTargets = state.pickTargets,
                        thumbsUpIds = state.thumbsUpIds,
                        reportedIds = state.reportedIds,
                        userName = state.userName,
                        onboarding = state.onboarding,
                    )

                // 모드 진입 후 첫 입력: 턴만 채운다(새 AI 턴 = +1).
                else -> state.copy(userText = event.text, turnSeq = state.turnSeq + 1)
            }

            is ChatContract.Event.SplitContinued ->
                state.copy(
                    history = state.freeze() + ChatMessage.User(event.text),
                    assistantText = null,
                    resultCards = emptyList(),
                    splitOptions = emptyList(),
                    resultVisible = false,
                    thinking = true,
                    // freeze가 안내 버블을 히스토리에 남겼다 — 플래그까지 들고 가면 두 번 그려진다.
                    onboardingFailure = null,
                    // 새 decompose 턴 — 직전 sp_turn의 👍/신고 대상과 분리된다.
                    turnSeq = state.turnSeq + 1,
                    // 직전 턴의 편집 상태 정리(맵 누적 방지 + 열린 편집 시트의 카드가 사라짐).
                    cardDrafts = emptyMap(),
                    detailCardId = null,
                )

            // BD 픽 토글: 상한을 넘는 체크 시도는 상태를 바꾸지 않고 pickLimitHit만 세워 카드 내
            // 캡션으로 안내한다; 성공 토글(체크/해제)은 캡션을 지운다.
            is ChatContract.Event.CardToggled -> when {
                event.id in state.checkedCardIds ->
                    state.copy(checkedCardIds = state.checkedCardIds - event.id, pickLimitHit = false)
                state.checkedCardIds.size >= state.pickLimit ->
                    state.copy(pickLimitHit = true)
                else ->
                    state.copy(checkedCardIds = state.checkedCardIds + event.id, pickLimitHit = false)
            }

            // 온보딩 순수 재구성 — **대상 없는 쪼개기**로 연다: splitTarget/pickTargets의 기본값이
            // 곧 write-first 질문 버블이 뜨는 조건이다. userName만 유지, 나머지 기본값(turnSeq 0
            // 리셋은 피드백 세트도 함께 비워 재사용될 id에 유령 표시가 없다).
            ChatContract.Event.OnboardingStarted ->
                ChatContract.State(
                    history = onboardingGreetingHistory(),
                    mode = ChatMode.Split,
                    chipEntered = false,
                    onboarding = true,
                    userName = state.userName,
                )

            is ChatContract.Event.SplitPickToggled ->
                state.copy(splitPickId = if (state.splitPickId == event.id) null else event.id)

            ChatContract.Event.SplitSkipped ->
                ChatContract.State(
                    history = state.freeze() + ChatMessage.User(SPLIT_SKIP_LABEL),
                    mode = ChatMode.None,
                    // AI 턴 아님 — +1 없이 승계만(리셋하면 다음 모드가 id를 재사용한다).
                    turnSeq = state.turnSeq,
                    entry = state.entry,
                    pickLimit = state.pickLimit,
                    pickTargets = state.pickTargets,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )

            is ChatContract.Event.CardDetailOpened ->
                state.copy(detailCardId = event.id)

            ChatContract.Event.CardDetailClosed ->
                state.copy(detailCardId = null)

            is ChatContract.Event.CardDraftUpdated ->
                state.copy(cardDrafts = state.cardDrafts + (event.id to event.draft))

            is ChatContract.Event.ThumbsUpToggled ->
                state.copy(thumbsUpIds = state.thumbsUpIds.toggle(event.id))

            is ChatContract.Event.ReportOpened -> state.copy(reportTargetId = event.id)

            ChatContract.Event.ReportClosed -> state.copy(reportTargetId = null)

            is ChatContract.Event.ReportSubmitted ->
                state.copy(reportedIds = state.reportedIds + event.id)

            // 인사만 남기는 풀 리셋 — userName은 유지한다: onEnter가 매 오픈 이것을 dispatch하므로
            // 떨구면 이름 Flow가 재방출될 때까지 인사가 잠깐 탈개인화된다. turnSeq 0 + 피드백 세트
            // 클리어 = 재사용될 결과 id에 딸린 유령 표시 없음.
            ChatContract.Event.FlowReset ->
                ChatContract.State(
                    history = greetingHistory(),
                    userName = state.userName,
                )

            // 결과를 얼리고 아래에서 재실행. 둘 다 새 AI 턴이라 +1 — BD/AD/CV는 뒤따르는
            // TurnSubmitted가 한 번 더 올리지만 단조 증가 카운터라 값이 건너뛰어도 무방하다.
            ChatContract.Event.Regenerated -> when (state.mode) {
                ChatMode.BrainDump, ChatMode.QuickAdd, ChatMode.WhatNow ->
                    ChatContract.State(
                        history = state.freeze(),
                        mode = state.mode,
                        chipEntered = false,
                        turnSeq = state.turnSeq + 1,
                        entry = state.entry,
                        pickLimit = state.pickLimit,
                        pickTargets = state.pickTargets,
                        thumbsUpIds = state.thumbsUpIds,
                        reportedIds = state.reportedIds,
                        userName = state.userName,
                        onboarding = state.onboarding,
                    )
                ChatMode.Split ->
                    ChatContract.State(
                        history = state.freeze(),
                        mode = ChatMode.Split,
                        chipEntered = false,
                        splitTarget = state.splitTarget,
                        splitTargetId = state.splitTargetId,
                        fromContext = state.fromContext,
                        aiSessionId = state.aiSessionId,
                        thinking = true,
                        turnSeq = state.turnSeq + 1,
                        entry = state.entry,
                        pickLimit = state.pickLimit,
                        pickTargets = state.pickTargets,
                        thumbsUpIds = state.thumbsUpIds,
                        reportedIds = state.reportedIds,
                        userName = state.userName,
                        onboarding = state.onboarding,
                    )
                ChatMode.None -> state
            }

            ChatContract.Event.ThinkingStarted ->
                state.copy(
                    thinking = true,
                    resultVisible = false,
                    assistantText = null,
                    resultCards = emptyList(),
                    splitOptions = emptyList(),
                    whatNowRec = null,
                    onboardingFailure = null,
                    // 새 턴은 픽/편집 상태를 이어받지 않는다 — 턴 스코프 id로 매칭은 안 되지만
                    // 명시적으로 비우는 쪽이 분명하고 맵 누적도 막는다.
                    checkedCardIds = emptySet(),
                    pickLimitHit = false,
                    splitPickId = null,
                    savedTasks = emptyList(),
                    cardDrafts = emptyMap(),
                    detailCardId = null,
                )

            is ChatContract.Event.AiCardsRevealed ->
                state.copy(
                    thinking = false,
                    resultVisible = event.cards.isNotEmpty(),
                    assistantText = event.assistantText,
                    resultCards = event.cards,
                    splitOptions = event.options,
                    onboardingFailure = null,
                    aiSessionId = event.sessionId ?: state.aiSessionId,
                )

            is ChatContract.Event.WhatNowRevealed ->
                state.copy(
                    thinking = false,
                    resultVisible = true,
                    assistantText = event.assistantText,
                    whatNowRec = event.rec,
                    aiSessionId = event.sessionId ?: state.aiSessionId,
                )

            // 실패: 인디케이터만 내린다(메시지·Split 대상은 유지, 에러는 스낵바) — 재시도 가능.
            ChatContract.Event.AiFailed -> state.copy(thinking = false)

            is ChatContract.Event.OnboardingDecomposeFailed ->
                state.copy(
                    thinking = event.willRetry,
                    onboardingFailure = if (event.willRetry) {
                        OnboardingAiFailure.Retrying
                    } else {
                        OnboardingAiFailure.Exhausted
                    },
                )

            is ChatContract.Event.Committed ->
                state.copy(
                    committed = true,
                    savedCount = event.count,
                    savedTitle = event.title,
                    savedTasks = event.savedTasks,
                    // 방금 저장한 항목이 곧바로 쪼개기 후보가 된다. BD 외 모드는 빈 리스트라 옛
                    // 후보도 함께 비운다 — 저장으로 상황이 바뀌었으니 재판정이 다시 채운다.
                    pickTargets = event.savedTasks,
                    detailCardId = null,
                )

            is ChatContract.Event.UserNameChanged -> state.copy(userName = event.name)
        }

    /**
     * Sheet-open init(오픈당 1회 — 가드는 [com.untangle.feature.chat.ChatSheet]). 진입 우선순위
     * `onboarding`([enterOnboarding] — FlowReset 없이 순수 재구성) > [itemId](제목 조회 → 컨텍스트
     * 마운트 + decompose) > [startMode](칩 탭과 똑같은 ModeSelected — 구별 불가); 그 외 평범한
     * 재방문은 [resolveEntry]가 오늘 배정 개수로 대화를 정한다(이 경로 없이는 인사만 남는다).
     * 프로세스 데스 복원은 진입 사실을 기억하지 않아(온보딩 플래그만 예외) 스크롤백만 복원되고
     * 진행 중이던 턴은 리셋된다.
     */
    private fun onEnter(itemId: String?, onboarding: Boolean, startMode: ChatStartMode?) {
        // 오버레이 VM은 시트 close를 넘어 살아남는다 — 직전 오픈에서 결과를 못 보고 나간 턴은 여기서
        // BOUNCE로 회수한다(그러지 않으면 다음 오픈의 턴 시간에 섞인다).
        tti.cancelAll()
        if (onboarding) {
            enterOnboarding()
            return
        }
        // 일반 진입: 남은 온보딩 플래그를 지운다 — 이후 프로세스 데스 복원이 온보딩 경로로 새지 않게.
        savedStateHandle[KEY_ONBOARDING] = false
        dispatch(ChatContract.Event.FlowReset)
        resetSplitLedger()
        turnPromptAt = nowMs()
        if (itemId != null) {
            viewModelScope.launch {
                val title = repository.getSplitTargetTitle(itemId) ?: "이 할 일"
                dispatch(ChatContract.Event.ContextEntered(itemId, title))
                startSplitLedger(itemId, SplitTrigger.EditSheet)
                handleDecompose(ChatTti.SPLIT_START) {
                    repository.startDecompose(title, instruction = null)
                }
            }
            return
        }
        viewModelScope.launch { resolveEntry(startMode) }
    }

    /**
     * 오늘 배정 개수로 진입/다음 단계를 정한다 — 진입 직후와 저장/스킵 직후가 **이 한 함수**를
     * 공유해 안내가 갈라지지 않는다. [startMode]는 판정을 [ChatEntry.Standard]로 눌러 그 진입
     * 계약을 지키되 **정원이 찬 날엔 판정이 이긴다** — 그러지 않으면 담을 자리가 없는 날에도 BD가
     * 열려 정원 밖 저장 경로가 생긴다. 후보는 분기와 무관하게 실어 보낸다 — 카드가 뜨지 않는
     * 분기에선 아무도 읽지 않는다.
     */
    private suspend fun resolveEntry(startMode: ChatStartMode? = null) {
        val snapshot = repository.homeSnapshot()
        val honorStartMode = startMode != null && !snapshot.isFull
        dispatch(
            ChatContract.Event.EntryResolved(
                entry = if (honorStartMode) ChatEntry.Standard else snapshot.toChatEntry(),
                candidates = snapshot.activeTasks,
                pickLimit = snapshot.pickLimit(),
            ),
        )
        // 칩 탭이 만드는 것과 정확히 같은 이벤트 — `Intent.SelectMode` 라우팅과 동일. 판정에
        // 양보한 경우엔 반드시 함께 막는다: BD가 방금 세운 모드를 덮어써 차단이 무효가 된다.
        if (honorStartMode) startMode?.let { dispatch(ChatContract.Event.ModeSelected(it.toChatMode())) }
        // 어느 분기든 방금 프롬프트를 띄웠다 — 응답 시간의 기준점은 분기와 무관하다.
        turnPromptAt = nowMs()
    }

    /**
     * 저장으로 바뀐 오늘 개수를 DB 기준으로 다시 재 상한만 갱신한다. [resolveEntry]로 흐름을 끊지
     * 않는 이유: 쏟아내기 저장은 쪼개기 질문으로 이어지는 자기 계약이 있어 재판정이 그 대화를
     * 갈아엎는다 — 정원은 지키되 대화는 그대로 둔다.
     */
    private suspend fun refreshPickLimit() {
        dispatch(ChatContract.Event.PickLimitRefreshed(repository.homeSnapshot().pickLimit()))
    }

    /**
     * 할 일을 만드는 write 하나를 띄운다 — [writeInFlight]가 서 있는 동안 재진입은 무시된다.
     * 해제는 `finally`라 취소·예외에도 잠기지 않는다.
     */
    private fun launchWrite(block: suspend () -> Unit) {
        if (writeInFlight) return
        writeInFlight = true
        viewModelScope.launch {
            try {
                block()
            } finally {
                writeInFlight = false
            }
        }
    }

    /**
     * 중립 진입 키([ChatStartMode], core:navigation) → 이 슬라이스의 `internal` 모드 — 번역은 여기서
     * 끝난다. 명시 `when`이라 진입 키가 늘면 컴파일 에러로 드러난다(조용한 누락 금지).
     */
    private fun ChatStartMode.toChatMode(): ChatMode = when (this) {
        ChatStartMode.BRAIN_DUMP -> ChatMode.BrainDump
    }

    /**
     * 온보딩 진입/재구성(fresh open·리셋·프로세스 데스 공용 단일 경로): 플래그 기록 → 시드 →
     * **완료 플래그를 여기서 기록**. 이 write가 "강제를 이번 세션으로 소진"하는 지점 — 게이트
     * pending은 곧 false로 흐르지만 app의 `onboardingSheetHeldOpen` 래치가 이번 세션을 끝까지 잡아
     * 두고, 다음 실행부터는 홈 직행이라 AI 호출이 계속 실패해도 dismiss 불가 시트에 갇히지 않는다.
     * Fire-and-forget: prefs 기록 실패가 대화를 막아선 안 되고, 최악은 다음 실행에 한 번 더 강제되는
     * 것뿐이다.
     */
    private fun enterOnboarding() {
        entryRestoreJob?.cancel()
        savedStateHandle[KEY_ONBOARDING] = true
        dispatch(ChatContract.Event.OnboardingStarted)
        resetSplitLedger()
        turnPromptAt = nowMs()
        onboardingStartedAt = nowMs()
        onboardingSavedCount = 0
        // 프로세스 데스 복원도 이 경로로 온다 — 재진입은 실제로 다시 들어온 것이라 한 번 더 기록되고,
        // 사람 수는 BigQuery에서 distinct로 센다.
        analyticsHelper.logOnboardingChatEntered()
        viewModelScope.launch { runCatchingCancellable { repository.setOnboardingChatDone() } }
    }

    /**
     * 온보딩 완주 — 완료 플래그([enterOnboarding])는 "한 번 열었다"는 뜻이라 완주를 세지 못한다.
     * [onboardingSavedCount]는 이 세션이 실제로 만든 할 일 수(BD 픽 + 쪼갠 단계)다.
     */
    private fun onGoHome() {
        analyticsHelper.logOnboardingCompleted(
            savedCount = onboardingSavedCount,
            elapsedMs = elapsedSince(onboardingStartedAt),
        )
        setSideEffect(ChatContract.SideEffect.NavigateHome)
    }

    /**
     * 시트가 닫혔다 — 시작된 쪼개기가 저장 없이 끝났다면 그 사실만 남긴다. 저장이 원장을 비우므로
     * 저장 후의 닫힘은 여기서 걸러진다.
     */
    private fun onSheetClosed() {
        val startedAt = splitStartedAt ?: return
        val state = currentState
        analyticsHelper.logSplitAbandoned(
            onboarding = state.onboarding,
            taskId = splitTaskId,
            // 떠날 때 화면에 있던 질문 번호 — 그 index의 답변 행이 없다는 사실이 곧 이탈 지점이다.
            lastQuestionIndex = splitQuestionsShown,
            sawResult = state.resultVisible && state.resultCards.isNotEmpty(),
            elapsedMs = nowMs() - startedAt,
        )
        resetSplitLedger()
    }

    /**
     * Split-pick [세분화하기]: 선택 task를 컨텍스트로 마운트하고 decompose 시작 — `addSplitTarget`
     * 없음(이미 Room에 있어 재add는 중복 저장), 담긴 단계는 `splitTargetId = pick.id` 아래로.
     * `echoTitle = true`: 고른 제목을 유저 말풍선으로 — 없으면 골라도 대화에 흔적이 없어 "반응이
     * 없다"고 읽힌다(정본 418:22293).
     */
    private fun onConfirmSplitPick() {
        val s = currentState
        val pick = s.pickTargets.find { it.id == s.splitPickId } ?: return
        dispatch(ChatContract.Event.ContextEntered(pick.id, pick.title, echoTitle = true))
        startSplitLedger(pick.id, SplitTrigger.Candidate)
        viewModelScope.launch {
            handleDecompose(ChatTti.SPLIT_START) {
                repository.startDecompose(pick.title, instruction = null)
            }
        }
    }

    /**
     * Split-pick [아직 없어] — 일반 챗 전용(온보딩은 쪼개기 1회 필수라 버튼 미렌더 + 가드 드랍).
     * 스킵도 한 단계의 종료라 곧바로 재판정([resolveEntry])으로 다음 안내를 붙인다.
     */
    private fun onDeclineSplit() {
        // 온보딩은 쪼개기가 본 작업이라 건너뛸 대상이 없다 — UI도 버튼을 안 그리지만 상태 판단은
        // 한 곳에서 끝낸다(같은 인텐트를 태울 다른 경로가 생길 수 있다).
        if (currentState.onboarding) return
        dispatch(ChatContract.Event.SplitSkipped)
        viewModelScope.launch { resolveEntry() }
    }

    /** 👍 토글 — analytics는 **켤 때만**(해제 제외) 1회 기록한다. */
    private fun onThumbsUp(id: String) {
        val turningOn = id !in currentState.thumbsUpIds
        dispatch(ChatContract.Event.ThumbsUpToggled(id))
        if (turningOn) analyticsHelper.logEvent(EVENT_THUMBS_UP)
    }

    /**
     * Report modal 제출 — fire-and-forget POST. Transcript는 제출 시점에 대상 라인을 플래그해
     * 직렬화, `content`는 사용자 detail 그대로(빈 값이면 repository가 wire 코드로 채운다). 모달은
     * 낙관적으로 즉시 닫고 결과는 스낵바 하나(시트 유지). `sessionId`는 **서버 AI 세션 id** —
     * 다른 값이면 백엔드가 `404 ai session not found`라 클라이언트 생성 uuid는 모든 신고를
     * 실패시킨다(AI 턴 전이면 null — 서버 수용). 접수됐을 때만 완료 표시 마킹, 실패는 스낵바만 —
     * 행이 남아 재시도할 수 있다.
     */
    private fun onSubmitReport(typeIndex: Int, detailText: String?) {
        val s = currentState
        val targetId = s.reportTargetId ?: return
        val reportType = ReportType.entries.getOrElse(typeIndex) { ReportType.OTHER }
        val sessionText = serializeTranscript(s.messages, targetId)
        val sessionId = s.aiSessionId?.takeIf { it.isNotBlank() }
        dispatch(ChatContract.Event.ReportClosed)
        viewModelScope.launch {
            // 빈 content의 폴백은 repository가 wire 코드로 채운다 — 여기서 한국어 라벨을 실으면
            // 같은 신고가 기기 언어에 따라 다른 몸통을 갖고, 그 정보는 `reportType`이 이미 담는다.
            val ok = reportRepository.submit(sessionId, sessionText, reportType, detailText.orEmpty())
            if (ok) dispatch(ChatContract.Event.ReportSubmitted(targetId))
            setSideEffect(
                ChatContract.SideEffect.ReportDone(
                    if (ok) uiText(R.string.chat_report_submit_success)
                    else uiText(R.string.chat_report_submit_failure),
                ),
            )
        }
    }

    /**
     * 저장/담기 — 실 todo 저장 후 대화 지속(dismiss/스낵바 없음). BD/QuickAdd/WhatNow는 최상위,
     * Split은 `splitTargetId` 아래 하위(리스트 순서 = 실행 순서). 커밋 값 = 체크된 카드의 draft +
     * 카드가 실어 온 서버 메타데이터(편집 표면이 없어 카드 원본에서 읽는다). Write가 끝난 뒤에만
     * Committed를 dispatch. 빈 체크/픽 없음은 방어적 no-op.
     */
    private fun onCommit() {
        val s = currentState
        val items = when (s.mode) {
            ChatMode.WhatNow -> {
                val title = s.whatNowRec?.taskTitle ?: return
                listOf(
                    CommittedTask(
                        title = title,
                        memo = null,
                        importance = Importance.MEDIUM,
                        estimatedMinutes = null,
                        // WhatNow의 wire 타입은 제목·이유·첫 걸음만 줘 실어 올 서버 메타데이터가 없다.
                        dueDate = null,
                        dueTime = null,
                        reminderMinutesBefore = null,
                        sourceExcerpt = null,
                    ),
                )
            }
            else -> {
                val checked = s.visibleCards.filter { s.isChecked(it.id) }
                if (checked.isEmpty()) return
                checked.sortedBy { it.order ?: 0 }.map { card ->
                    val d = s.effectiveDraft(card)
                    // 사용자가 고친 값은 draft에서, AI 메타데이터는 카드 원본에서 합친다(후자는 편집
                    // 표면이 없어 draft에 존재하지 않는다).
                    CommittedTask(
                        title = d.title,
                        memo = d.memo.ifBlank { null },
                        importance = d.importance,
                        estimatedMinutes = d.minutes,
                        dueDate = card.dueDate,
                        dueTime = card.dueTime,
                        reminderMinutesBefore = card.reminderMinutesBefore,
                        sourceExcerpt = card.sourceExcerpt,
                    )
                }
            }
        }
        val parentId = if (s.mode == ChatMode.Split) s.splitTargetId else null
        val raw = if (s.mode == ChatMode.Split) s.splitTarget else s.userText
        // Post-save copy: QuickAdd/WhatNow echo the saved title; Split names the parent; BrainDump the count.
        val savedTitle = when (s.mode) {
            ChatMode.QuickAdd -> items.firstOrNull()?.title
            ChatMode.Split -> s.splitTarget
            ChatMode.WhatNow -> items.firstOrNull()?.title
            else -> null
        }
        val mode = s.mode
        val onboarding = s.onboarding
        launchWrite {
            val saved = repository.commit(items, parentId, raw)
            logCommit(saved, mode, parentId, onboarding)
            // 온보딩 완료 플래그는 진입 한 지점([enterOnboarding])에서만 쓴다 — 여기 없음.
            dispatch(
                ChatContract.Event.Committed(
                    count = items.size,
                    title = savedTitle,
                    // BD만 저장 결과를 실어 split-pick 후보로 쓴다 — 타 모드는 기존 상태 유지.
                    savedTasks = if (mode == ChatMode.BrainDump) saved else emptyList(),
                ),
            )
            turnPromptAt = nowMs()
            // 저장은 **어느 모드든** 오늘 개수를 바꾼다. 쪼개기 저장은 한 단계가 끝난 것이라 재판정이
            // 다음 안내까지 붙이고, 그 외에는 대화를 끊지 않고 상한만 다시 잰다. 온보딩은 오늘 0개에서
            // 시작해 완주 CTA로 종결되는 자기 계약이라 둘 다 하지 않는다.
            if (!onboarding) {
                if (mode == ChatMode.Split) resolveEntry() else refreshPickLimit()
            }
        }
    }

    /**
     * 담기 한 번이 남기는 사실 — 저장된 행마다 [logTaskCreated], 그리고 그 담기가 쪼개기를 끝냈다면
     * [logTaskSplitSaved]. 반드시 write가 끝난 **뒤에** 부른다: 저장되지 않은 할 일이 로그에만
     * 존재하면 이후 어떤 집계도 그 유령을 분모에 넣는다.
     */
    private fun logCommit(
        saved: List<SavedTodo>,
        mode: ChatMode,
        parentId: String?,
        onboarding: Boolean,
    ) {
        val source = mode.committedTaskSource()
        saved.forEach { todo ->
            analyticsHelper.logTaskCreated(
                onboarding = onboarding,
                taskId = todo.id,
                source = source,
                sizeAtCreation = todo.estimatedMinutes,
                titleLength = todo.title.length,
                parentId = parentId,
            )
        }
        if (onboarding) onboardingSavedCount += saved.size
        if (mode != ChatMode.Split) return
        analyticsHelper.logTaskSplitSaved(
            onboarding = onboarding,
            taskId = parentId,
            subtaskCount = saved.size,
            elapsedMs = elapsedSince(splitStartedAt),
            regenerated = splitRegenerated,
        )
        resetSplitLedger()
    }

    /**
     * Input-bar send / option-chip tap — idle/awaiting이면 턴 시작, Split 무대상이면 write-first,
     * Split 대화 중이면 decompose 계속. 호출 중·결과 표시 중엔 inert(다시 작성하기 사용). 입력바가
     * 닫혀 있으면 no-op — UI가 이미 막지만 상태 판단은 한 곳에서 끝내고, 옵션 칩 같은 다른 경로도
     * 같은 인텐트를 태울 수 있다.
     */
    private fun onSend(text: String) {
        val s = currentState
        if (!s.inputEnabled) return
        when {
            // Idle/post-save: 새 brain dump(reduce가 현재 세그먼트를 얼린다). 온보딩은 저장 후
            // 입력바가 닫혀 여기 닿지 않는다(위 inputEnabled 방어).
            s.committed || s.mode == ChatMode.None -> startBrainDump(text)

            s.mode == ChatMode.BrainDump && !s.thinking && !s.resultVisible -> startBrainDump(text)

            s.mode == ChatMode.QuickAdd && !s.thinking && !s.resultVisible -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                dispatch(ChatContract.Event.ThinkingStarted)
                viewModelScope.launch { handleSingleAdd(text) }
            }

            s.mode == ChatMode.WhatNow && !s.thinking && !s.resultVisible -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                dispatch(ChatContract.Event.ThinkingStarted)
                viewModelScope.launch { handleSuggest(text) }
            }

            // Split write-first: 적은 일을 새 활성 최상위 todo로 저장한 뒤 decompose를 시작한다.
            s.mode == ChatMode.Split && s.splitTarget == null -> {
                launchWrite {
                    val id = repository.addSplitTarget(text)
                    if (id != null) {
                        analyticsHelper.logTaskCreated(
                            onboarding = s.onboarding,
                            taskId = id,
                            source = TaskSource.SplitTarget,
                            // 사용자가 적은 대상엔 예상 시간이 없다(AI가 뽑아 준 카드에만 있다).
                            sizeAtCreation = null,
                            titleLength = text.length,
                            parentId = null,
                        )
                        // 온보딩이 실제로 만든 할 일 — 분해가 실패해 CTA로 나가도 이 한 건은 홈에
                        // 남으므로 완주 지표가 화면과 어긋나지 않게 여기서 센다.
                        if (s.onboarding) onboardingSavedCount += 1
                        dispatch(ChatContract.Event.SplitTargetCreated(id, text))
                        startSplitLedger(id, SplitTrigger.WriteFirst)
                        handleDecompose(ChatTti.SPLIT_START) {
                            repository.startDecompose(text, instruction = null)
                        }
                    } else {
                        // 정원 만석: 저장하지 않고 같은 판정 함수로 되돌려 오늘 정한 일 중에서 고르게 한다.
                        // 생성도 쪼개기 시작도 없었으므로 그 계측·구간은 열지 않는다.
                        dispatch(ChatContract.Event.SplitTargetRejected(text))
                        resolveEntry()
                    }
                }
            }

            // Split 대화 중: decompose 계속(옵션 픽/타이핑 답).
            s.mode == ChatMode.Split && s.splitTarget != null && !s.thinking -> {
                analyticsHelper.logSplitQuestionAnswered(
                    onboarding = s.onboarding,
                    taskId = s.splitTargetId,
                    // 답이 향하는 곳은 지금 화면에 있는 질문이다 — 그 번호를 그대로 쓴다.
                    questionIndex = splitQuestionsShown,
                    // 서버가 준 선택지와 글자까지 같으면 칩 탭이다 — 두 경로가 같은 `Send`로 들어와
                    // 구분할 다른 표식이 없고, 같은 문장을 직접 친 경우도 의미상 같은 답이다.
                    fromOption = text in s.splitOptions,
                    elapsedMs = nowMs() - turnPromptAt,
                )
                dispatch(ChatContract.Event.SplitContinued(text))
                viewModelScope.launch {
                    // API 선택과 trace 이름은 **같은 값**에서 나온다 — 갈라지면 폴백이 이어가기로
                    // 기록돼 지표가 요청 종류와 어긋난다.
                    val session = currentState.aiSessionId
                    handleDecompose(
                        if (session != null) ChatTti.SPLIT_CONTINUE else ChatTti.SPLIT_START,
                    ) {
                        if (session != null) repository.continueDecompose(session, text)
                        else repository.startDecompose(currentState.splitTarget.orEmpty(), instruction = text)
                    }
                }
            }

            else -> Unit
        }
    }

    /** Start (or retry) a BrainDump turn: submit the text, show the indicator, call the AI. */
    private fun startBrainDump(text: String) {
        analyticsHelper.logBrainDumpSubmitted(
            onboarding = currentState.onboarding,
            inputLength = text.length,
            elapsedMs = nowMs() - turnPromptAt,
        )
        dispatch(ChatContract.Event.TurnSubmitted(text))
        dispatch(ChatContract.Event.ThinkingStarted)
        viewModelScope.launch { handleDump(text) }
    }

    /**
     * 다시 작성/정리/쪼개기 — BD/AD/CV는 입력 대기로 리셋(재전송이 AI를 재실행), Split은 "더 잘게"
     * 힌트로 즉시 재실행(세션이 없으면 새로 시작).
     */
    private fun onRegenerate() {
        val s = currentState
        when {
            s.mode == ChatMode.Split && s.splitTarget != null -> {
                splitRegenerated = true
                dispatch(ChatContract.Event.Regenerated)
                viewModelScope.launch {
                    // API 선택과 trace 이름은 **같은 값**에서 나온다(위 이어가기와 동일 제약).
                    val session = currentState.aiSessionId
                    handleDecompose(
                        if (session != null) ChatTti.SPLIT_CONTINUE else ChatTti.SPLIT_START,
                    ) {
                        if (session != null) repository.continueDecompose(session, REGEN_SPLIT_MESSAGE)
                        else repository.startDecompose(currentState.splitTarget.orEmpty(), instruction = null)
                    }
                }
            }

            // BD 다시 정리하기: 마지막 dump 텍스트를 캡처해 아래 세그먼트에서 자동 재실행 —
            // 재타이핑 불필요.
            s.mode == ChatMode.BrainDump && s.userText != null -> {
                val text = s.userText
                dispatch(ChatContract.Event.Regenerated)
                startBrainDump(text)
            }

            else -> dispatch(ChatContract.Event.Regenerated)
        }
    }

    private suspend fun handleDump(text: String) {
        val calledAt = nowMs()
        val trace = ChatTti.BRAIN_DUMP
        tti.start(trace)
        when (val outcome = repository.dump(text)) {
            is ChatOutcome.Success -> {
                val r = outcome.value
                // [reveal] 가드보다 앞이다 — 응답은 도착했고, 그 왕복 시간은 화면에 반영됐는지와 무관한
                // 사실이다(가드에 걸리면 사용자가 못 봤다는 것일 뿐).
                analyticsHelper.logBrainDumpResult(
                    onboarding = currentState.onboarding,
                    extractedCount = r.tasks.size,
                    latencyMs = nowMs() - calledAt,
                )
                reveal(ChatMode.BrainDump) {
                    ChatContract.Event.AiCardsRevealed(
                        assistantText = r.assistantText.ifBlank { BD_RESULT_FALLBACK },
                        cards = r.tasks.toCards("bd", currentState.turnSeq),
                        options = emptyList(),
                        sessionId = r.sessionId,
                    )
                }
                // [reveal]이 모드/thinking 가드로 결과를 떨궈도 닫는다 — AI 턴 자체는 끝났다.
                tti.end(trace, TtiOutcome.SUCCESS)
            }
            is ChatOutcome.Failure -> {
                failAi(ChatMode.BrainDump, outcome.status)
                tti.end(trace, TtiOutcome.FAILURE)
            }
        }
    }

    private suspend fun handleSingleAdd(text: String) {
        val trace = ChatTti.QUICK_ADD
        tti.start(trace)
        when (val outcome = repository.singleAdd(text)) {
            is ChatOutcome.Success -> {
                val r = outcome.value
                reveal(ChatMode.QuickAdd) {
                    ChatContract.Event.AiCardsRevealed(
                        assistantText = r.assistantText.ifBlank { AD_RESULT_FALLBACK },
                        cards = r.task?.let { listOf(it).toCards("ad", currentState.turnSeq) } ?: emptyList(),
                        options = emptyList(),
                        sessionId = r.sessionId,
                    )
                }
                tti.end(trace, TtiOutcome.SUCCESS)
            }
            is ChatOutcome.Failure -> {
                failAi(ChatMode.QuickAdd, outcome.status)
                tti.end(trace, TtiOutcome.FAILURE)
            }
        }
    }

    private suspend fun handleSuggest(text: String) {
        val trace = ChatTti.WHAT_NOW
        tti.start(trace)
        when (val outcome = repository.suggest(text)) {
            is ChatOutcome.Success -> {
                val r = outcome.value
                reveal(ChatMode.WhatNow) {
                    ChatContract.Event.WhatNowRevealed(
                        assistantText = r.assistantText.ifBlank { CV_INTRO },
                        rec = WhatNowRecommendation(
                            taskTitle = r.nowTaskTitle,
                            reason = r.nowTaskReason,
                            firstStep = r.nowTaskFirstStep,
                        ),
                        sessionId = r.sessionId,
                    )
                }
                tti.end(trace, TtiOutcome.SUCCESS)
            }
            is ChatOutcome.Failure -> {
                failAi(ChatMode.WhatNow, outcome.status)
                tti.end(trace, TtiOutcome.FAILURE)
            }
        }
    }

    /**
     * 온보딩은 나갈 문이 홈 CTA 하나뿐이라 실패를 **한 번 더** 시도한 뒤에야 그 문을 연다(일반 챗은
     * 재시도 0 = 현행). 횟수를 지역 변수로 세므로 반복은 `1 + `[ONBOARDING_DECOMPOSE_RETRIES]로 고정
     * — 상태를 보고 재호출하면 루프가 열릴 수 있다.
     *
     * trace는 **한 번만** 열고 닫는다: [ChatTti]의 구간 정의가 "다시 입력 가능해진 순간까지"라 체감
     * 대기는 재시도를 포함한다(중간 시도는 [TtiStage.RETRY]로 남는다). 같은 이유로 `chat_ai_failed`도
     * 최종 1회만 — repository가 이미 내부 재시도를 접어 올리므로 이 이벤트의 뜻은 "요청 1건"이 아니라
     * "이 턴이 실패했다"이고, 중간까지 세면 온보딩 실패율이 일반 챗과 비교 불가해진다.
     */
    private suspend fun handleDecompose(
        trace: String,
        call: suspend () -> ChatOutcome<DecomposeResult>,
    ) {
        tti.start(trace)
        val onboarding = currentState.onboarding
        var retriesLeft = if (onboarding) ONBOARDING_DECOMPOSE_RETRIES else 0
        var attempt = 1
        while (true) {
            when (val outcome = call()) {
                is ChatOutcome.Success -> {
                    val r = outcome.value
                    // items == null → 질문 턴(옵션만); firstStep은 단계 앞에 붙여 담기가 첫 하위로 저장한다.
                    val cards = r.items
                        ?.let { (listOfNotNull(r.firstStep) + it).toCards("sp", currentState.turnSeq) }
                        ?: emptyList()
                    val shown = reveal(ChatMode.Split) {
                        ChatContract.Event.AiCardsRevealed(
                            assistantText = r.assistantText.ifBlank { SP_RESULT_FALLBACK },
                            cards = cards,
                            options = r.options,
                            sessionId = r.sessionId,
                        )
                    }
                    if (shown) logDecomposeTurn(cards.size, r.options.size)
                    tti.end(trace, TtiOutcome.SUCCESS)
                    return
                }
                is ChatOutcome.Failure -> {
                    // reveal/failAi와 같은 가드 — 모드가 바뀌었거나 턴이 이미 닫혔으면 손대지 않는다.
                    if (currentState.mode != ChatMode.Split || !currentState.thinking) {
                        tti.end(trace, TtiOutcome.FAILURE)
                        return
                    }
                    if (retriesLeft > 0) {
                        retriesLeft--
                        attempt++
                        dispatch(ChatContract.Event.OnboardingDecomposeFailed(willRetry = true))
                        tti.stage(trace, TtiStage.RETRY, mapOf("attempt" to attempt.toString()))
                        continue
                    }
                    if (onboarding) {
                        // 스낵바는 띄우지 않는다 — 같은 사실을 버블과 두 번 말하지 않게.
                        dispatch(ChatContract.Event.OnboardingDecomposeFailed(willRetry = false))
                        analyticsHelper.logChatAiFailed(
                            onboarding = true,
                            mode = ChatMode.Split,
                            status = outcome.status,
                        )
                        turnPromptAt = nowMs()
                    } else {
                        failAi(ChatMode.Split, outcome.status)
                    }
                    tti.end(trace, TtiOutcome.FAILURE)
                    return
                }
            }
        }
    }

    /**
     * Apply a reveal event only if the launching [mode] is still active and the call still in flight —
     * await 중 모드 전환/리셋이 stale 결과를 흘리지 못하게. 반환값은 **실제로 화면에 반영됐는가** —
     * `_shown` 계측이 이 답을 받아야 이름과 사실이 어긋나지 않는다.
     */
    private fun reveal(mode: ChatMode, event: () -> ChatContract.Event): Boolean {
        if (currentState.mode != mode || !currentState.thinking) return false
        dispatch(event())
        // 결과가 떴다 = 공이 사용자에게 넘어갔다. 다음 행동까지의 시간은 여기부터 잰다.
        turnPromptAt = nowMs()
        return true
    }

    /** Drop the indicator and show the error snackbar — guarded like [reveal]. */
    private fun failAi(mode: ChatMode, status: HttpResponseStatus?) {
        if (currentState.mode != mode || !currentState.thinking) return
        dispatch(ChatContract.Event.AiFailed)
        analyticsHelper.logChatAiFailed(
            onboarding = currentState.onboarding,
            mode = mode,
            status = status,
        )
        turnPromptAt = nowMs()
        setSideEffect(ChatContract.SideEffect.ShowMessage(status.toUserMessage()))
    }

    /**
     * decompose 턴 하나가 화면에 반영됐다 — 단계가 나왔으면 구체화가 끝난 것이고, 아니면 되물은 것이다.
     * 분기 기준은 `items != null`이 아니라 **그려진 카드 수**다: 빈 목록이 와도 화면은 질문 턴과 똑같이
     * 보이므로, 화면이 쓰는 판정을 그대로 써야 로그가 화면과 갈리지 않는다.
     *
     * 재시도(503/타임아웃)는 repository 안에서 끝나 이 함수까지 한 번만 온다. [다시 쪼개기]는 새 턴이라
     * 새 번호를 받는다(같은 번호의 중복이 아니다).
     */
    private fun logDecomposeTurn(stepCount: Int, optionCount: Int) {
        if (stepCount > 0) {
            analyticsHelper.logSplitResultShown(
                onboarding = currentState.onboarding,
                taskId = splitTaskId,
                stepCount = stepCount,
                questionCount = splitQuestionsShown,
                elapsedMs = elapsedSince(splitStartedAt),
            )
            return
        }
        splitQuestionsShown += 1
        analyticsHelper.logSplitQuestionShown(
            onboarding = currentState.onboarding,
            taskId = splitTaskId,
            questionIndex = splitQuestionsShown,
            optionCount = optionCount,
        )
    }

    /** 쪼개기 구간 시작 — 시각·질문 수·재생성 여부가 여기서 리셋되고 [logSplitAbandoned]가 읽는다. */
    private fun startSplitLedger(taskId: String, trigger: SplitTrigger) {
        splitStartedAt = nowMs()
        splitTaskId = taskId
        splitQuestionsShown = 0
        splitRegenerated = false
        analyticsHelper.logSplitStarted(
            onboarding = currentState.onboarding,
            taskId = taskId,
            trigger = trigger,
        )
    }

    private fun resetSplitLedger() {
        splitStartedAt = null
        splitTaskId = null
        splitQuestionsShown = 0
        splitRegenerated = false
    }

    /** 노출 1건 = 요약 이벤트 하나 + 후보 수만큼의 행, [impressionId]로 묶인다(GA4엔 배열이 없다). */
    private fun logCandidateExposure(state: ChatContract.State) {
        val candidates = state.pickTargets
        if (candidates.isEmpty()) return
        val impressionId = UUID.randomUUID().toString()
        val trigger = if (state.mode == ChatMode.BrainDump) {
            CandidateTrigger.AfterSave
        } else {
            CandidateTrigger.EntryPolicy
        }
        analyticsHelper.logSplitCandidatesShown(
            onboarding = state.onboarding,
            impressionId = impressionId,
            candidateCount = candidates.size,
            trigger = trigger,
        )
        candidates.forEachIndexed { index, candidate ->
            analyticsHelper.logSplitCandidateImpression(
                onboarding = state.onboarding,
                impressionId = impressionId,
                index = index,
                taskId = candidate.id,
                sizeAtCreation = candidate.estimatedMinutes,
                subtaskCount = candidate.subtaskCount,
            )
        }
    }

    private fun nowMs(): Long = System.nanoTime() / NANOS_PER_MILLI

    private fun elapsedSince(startedAt: Long?): Long? = startedAt?.let { nowMs() - it }

    /**
     * AI drafts → 턴 스코프 id([cardId])의 presentation 카드. [turnSeq]는 호출부의
     * `currentState.turnSeq` — 모든 AI 호출은 턴 시작 이벤트가 `+1`을 dispatch한 **뒤에** 뜨고
     * 읽기~reveal 사이 suspend가 없어, 정확히 이 카드들의 턴 값이다(결과 버블 id와 같은 값).
     */
    private fun List<Task>.toCards(prefix: String, turnSeq: Int): List<SuggestionCard> =
        mapIndexed { index, draft ->
            SuggestionCard(
                id = cardId(prefix, index, turnSeq),
                title = draft.title,
                memo = draft.memo,
                importance = draft.importance,
                estimateMinutes = draft.estimatedMinutes,
                order = index + 1,
                // 서버 메타데이터 carry-through — [onCommit]이 draft 편집값과 합쳐 저장한다.
                dueDate = draft.dueDate,
                dueTime = draft.dueTime,
                reminderMinutesBefore = draft.reminderMinutesBefore,
                sourceExcerpt = draft.sourceExcerpt,
            )
        }

    /** HTTP status (`null` = offline / transport failure) → user-facing snackbar copy. */
    private fun HttpResponseStatus?.toUserMessage(): UiText = when {
        this == null -> uiText(R.string.chat_error_offline)
        code == 429 -> uiText(R.string.chat_error_rate_limited)
        code in 500..599 -> uiText(R.string.chat_error_server_busy)
        code == 422 || code == 400 -> uiText(R.string.chat_error_bad_request)
        code == 404 -> uiText(R.string.chat_error_session_expired)
        code == 401 || code == 403 -> uiText(R.string.chat_error_unauthorized)
        else -> uiText(R.string.chat_error_unknown)
    }

    private fun Set<String>.toggle(id: String): Set<String> =
        if (id in this) this - id else this + id

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L

        /** Analytics event for a 👍 on an AI message (≤40 chars, alnum+underscore, letter-first). */
        const val EVENT_THUMBS_UP = "chat_ai_thumbs_up"

        /**
         * Result-bubble fallbacks when the server returns a blank assistantText.
         *
         * 리소스가 아닌 이유: `State.assistantText`를 거쳐 [ChatMessage.Ai]의 `text`가 되어
         * 히스토리에 **직렬화**된다 — 옮기려면 payload가 문구 대신 키를 싣도록 모델을 바꿔야
         * 한다(#234 2단계). WhatNow의 이유 폴백은 렌더 전용이라 여기 없다(`WhatNowPick` 마커가
         * State에서 읽고 `freeze()`가 그 마커를 떨군다) — `chat_what_now_reason_fallback`.
         */
        const val BD_RESULT_FALLBACK = "해야 할 일을 이렇게 정리해 봤어요."
        const val AD_RESULT_FALLBACK = "말씀하신 내용을 바탕으로 할 일을 정리했어요."
        const val SP_RESULT_FALLBACK = "아래와 같은 단계로 나눠봤어요."

        /** The "make it finer" hint sent when the user taps 더 쪼개기 on a Split result. */
        const val REGEN_SPLIT_MESSAGE = "더 잘게 쪼개주세요"
    }
}
