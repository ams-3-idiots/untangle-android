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
import com.untangle.core.navigation.ChatStartMode
import com.untangle.core.network.error.HttpResponseStatus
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

private const val KEY_HISTORY = "chat_history"

private const val ONBOARDING_DECOMPOSE_RETRIES = 1

/**
 * 없으면 락이 생긴다: 완료 플래그가 착지하기 전에 프로세스가 죽으면 게이트는 여전히 시트를
 * 강제하는데 `ChatSheet`의 `rememberSaveable` 가드는 복원돼 `Enter`를 다시 쏘지 않는다 → 온보딩
 * 시드 없는 dismiss 불가 시트만 남는다.
 */
private const val KEY_ONBOARDING = "chat.onboarding"

/** 0부터 다시 세면 새 턴이 복원된 스크롤백에 남은 결과 id를 재사용한다(신고가 두 줄을 지목). */
private const val KEY_TURN_SEQ = "chat.turn_seq"

private fun restoreInitialHistory(handle: SavedStateHandle): List<ChatMessage> {
    if (handle.get<Boolean>(KEY_ONBOARDING) == true) return onboardingGreetingHistory()
    val restored = handle.get<String>(KEY_HISTORY)?.let { json ->
        runCatching { Json.decodeFromString<List<ChatMessage>>(json) }.getOrNull()
    }
    return restored?.takeIf { it.isNotEmpty() } ?: greetingHistory()
}

/**
 * 이 이름이 곧 콘솔 지표 키다. 쪼개기의 분리 축이 **요청 종류**인 이유: 이름은 추적을 **열 때**
 * 정해져야 하는데(Firebase `Trace` 이름은 생성 시 고정) 응답 모양은 그때 알 수 없다.
 */
private object ChatTti {
    const val BRAIN_DUMP = "chat:brain_dump"

    // 도달 경로 없음 — 4모드 칩이 은퇴해 콘솔에서 이 둘은 영원히 비어 있다(핸들러·서버 API는
    // 살아 있어 진입점이 돌아오면 그대로 발화한다).
    const val QUICK_ADD = "chat:quick_add"
    const val WHAT_NOW = "chat:what_now"

    const val SPLIT_START = "chat:split_start"
    const val SPLIT_CONTINUE = "chat:split_continue"
}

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

    /** 시계는 [System.nanoTime] — 벽시계는 보정에 점프하고 `SystemClock`은 JVM 테스트에서 던진다. */
    private var turnPromptAt: Long = nowMs()
    private var splitStartedAt: Long? = null
    private var splitTaskId: String? = null

    /** 지금까지 **뜬** 질문 수 — 답한 횟수를 세면 [다시 쪼개기]가 낀 대화에서 번호가 어긋난다. */
    private var splitQuestionsShown: Int = 0
    private var splitRegenerated: Boolean = false
    private var onboardingStartedAt: Long? = null
    private var onboardingSavedCount: Int = 0

    /** 더블탭 래치 — `committed`·`splitTarget`은 write가 **반환된 뒤에야** 서서 상태로는 못 막는다. */
    private var writeInFlight = false

    /** 온보딩 진입이 확정되면 취소한다 — 늦게 도착한 판정이 온보딩 시드를 덮어 재방문 안내가 뜬다. */
    private var entryRestoreJob: Job? = null

    init {
        viewModelScope.launch {
            var wasVisible = false
            uiState.collect { state ->
                val visible = state.splitPickVisible
                if (visible && !wasVisible) logCandidateExposure(state)
                wasVisible = visible
            }
        }

        viewModelScope.launch {
            uiState.map { it.history }.distinctUntilChanged().collect { history ->
                savedStateHandle[KEY_HISTORY] = Json.encodeToString(history)
            }
        }

        viewModelScope.launch {
            uiState.map { it.turnSeq }.distinctUntilChanged().collect { turnSeq ->
                savedStateHandle[KEY_TURN_SEQ] = turnSeq
            }
        }

        viewModelScope.launch {
            repository.observeUserName().collect { name ->
                dispatch(ChatContract.Event.UserNameChanged(name))
            }
        }

        // 프로세스 데스 후 재생성엔 `Enter`가 오지 않는다(ChatSheet의 rememberSaveable 가드).
        if (savedStateHandle.get<Boolean>(KEY_ONBOARDING) == true) {
            enterOnboarding()
        } else if (savedStateHandle.get<String>(KEY_HISTORY) != null) {
            // 다시 세우지 않으면 `entry`/`pickLimit`/`pickTargets`가 기본값으로 돌아가 정원이 찬
            // 날에도 세 개를 더 담을 수 있다.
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
            is ChatContract.Event.EntryResolved -> {
                val frozen = state.freeze()
                val turns = entryTurns(event.entry)
                ChatContract.State(
                    // 프로세스 데스 복원은 그 안내로 끝나는 history를 되살린 뒤 판정을 다시 세운다
                    // — 꼬리를 안 보면 같은 버블이 두 번 붙는다(세션 중 재판정은 꼬리가 다르다).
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
                    // BD 인트로는 entryTurns가 아니라 activeSegment가 그려 위 꼬리 비교에 안 걸린다.
                    introShown = frozen.any { it is ChatMessage.Ai && it.id == BD_INTRO_ID },
                    turnSeq = state.turnSeq,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )
            }

            // Fresh-State 재구성 분기가 반드시 실어 나를 것: turnSeq·피드백 세트·userName·
            // onboarding·entry·pickLimit·pickTargets. 빠뜨리면 이름·온보딩 세션·피드백 표시가 조용히
            // 사라지고, 리셋된 카운터는 결과 id를 재발급하며, 선택 카드가 빈 채로 열린다.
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
                    turnSeq = state.turnSeq + 1,
                    entry = state.entry,
                    pickLimit = state.pickLimit,
                    pickTargets = state.pickTargets,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )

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

                // 직전 교환을 얼려 위에 남긴다 — copy로 userText만 덮으면 이어지는 ThinkingStarted가
                // 결과를 지워 직전 교환이 통째로 사라진다.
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
                    onboardingFailure = null,
                    turnSeq = state.turnSeq + 1,
                    cardDrafts = emptyMap(),
                    detailCardId = null,
                )

            is ChatContract.Event.CardToggled -> when {
                event.id in state.checkedCardIds ->
                    state.copy(checkedCardIds = state.checkedCardIds - event.id, pickLimitHit = false)
                state.checkedCardIds.size >= state.pickLimit ->
                    state.copy(pickLimitHit = true)
                else ->
                    state.copy(checkedCardIds = state.checkedCardIds + event.id, pickLimitHit = false)
            }

            // splitTarget/pickTargets의 기본값이 곧 write-first 질문 버블이 뜨는 조건이다.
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

            // userName을 떨구면 이름 Flow가 재방출될 때까지 인사가 탈개인화된다(매 오픈 dispatch).
            ChatContract.Event.FlowReset ->
                ChatContract.State(
                    history = greetingHistory(),
                    userName = state.userName,
                )

            // BD/AD/CV는 뒤따르는 TurnSubmitted가 turnSeq를 한 번 더 올린다 — 단조 증가라 무방.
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
                    pickTargets = event.savedTasks,
                    detailCardId = null,
                )

            is ChatContract.Event.UserNameChanged -> state.copy(userName = event.name)
        }

    /** 시트 오픈당 1회 — 가드는 [com.untangle.feature.chat.ChatSheet]. */
    private fun onEnter(itemId: String?, onboarding: Boolean, startMode: ChatStartMode?) {
        // 오버레이 VM은 시트 close를 넘어 살아남는다 — 직전 오픈에서 결과를 못 보고 나간 턴을
        // 여기서 BOUNCE로 회수하지 않으면 다음 오픈의 턴 시간에 섞인다.
        tti.cancelAll()
        if (onboarding) {
            enterOnboarding()
            return
        }
        // 남은 온보딩 플래그를 지운다 — 이후 프로세스 데스 복원이 온보딩 경로로 새지 않게.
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
     * [startMode]는 판정을 눌러 그 진입 계약을 지키되 **정원이 찬 날엔 판정이 이긴다** — 그러지
     * 않으면 담을 자리가 없는 날에도 BD가 열려 정원 밖 저장 경로가 생긴다.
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
        // 판정에 양보한 경우엔 이 dispatch도 함께 막혀야 한다 — BD가 방금 세운 모드를 덮어쓴다.
        if (honorStartMode) startMode?.let { dispatch(ChatContract.Event.ModeSelected(it.toChatMode())) }
        turnPromptAt = nowMs()
    }

    /** [resolveEntry] 대신 상한만 재는 이유: 쏟아내기 저장은 쪼개기 질문으로 이어지는 자기 계약이다. */
    private suspend fun refreshPickLimit() {
        dispatch(ChatContract.Event.PickLimitRefreshed(repository.homeSnapshot().pickLimit()))
    }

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

    private fun ChatStartMode.toChatMode(): ChatMode = when (this) {
        ChatStartMode.BRAIN_DUMP -> ChatMode.BrainDump
    }

    /**
     * 완료 플래그를 **완주가 아니라 진입에서** 기록한다 — 강제를 이번 세션으로 소진하는 지점이라 AI
     * 호출이 계속 실패해도 다음 실행은 홈으로 간다(이번 세션은 app의 래치가 잡는다). Fire-and-forget.
     */
    private fun enterOnboarding() {
        entryRestoreJob?.cancel()
        savedStateHandle[KEY_ONBOARDING] = true
        dispatch(ChatContract.Event.OnboardingStarted)
        resetSplitLedger()
        turnPromptAt = nowMs()
        onboardingStartedAt = nowMs()
        onboardingSavedCount = 0
        analyticsHelper.logOnboardingChatEntered()
        viewModelScope.launch { runCatchingCancellable { repository.setOnboardingChatDone() } }
    }

    /** 완료 플래그([enterOnboarding])는 "한 번 열었다"는 뜻이라 완주를 세지 못한다 — 여기가 완주다. */
    private fun onGoHome() {
        analyticsHelper.logOnboardingCompleted(
            savedCount = onboardingSavedCount,
            elapsedMs = elapsedSince(onboardingStartedAt),
        )
        setSideEffect(ChatContract.SideEffect.NavigateHome)
    }

    /** 저장이 원장을 비우므로 저장 후의 닫힘은 여기서 걸러진다. */
    private fun onSheetClosed() {
        val startedAt = splitStartedAt ?: return
        val state = currentState
        analyticsHelper.logSplitAbandoned(
            onboarding = state.onboarding,
            taskId = splitTaskId,
            lastQuestionIndex = splitQuestionsShown,
            sawResult = state.resultVisible && state.resultCards.isNotEmpty(),
            elapsedMs = nowMs() - startedAt,
        )
        resetSplitLedger()
    }

    /** `addSplitTarget`을 부르지 않는다 — 이미 Room에 있는 task라 재add는 중복 저장이다. */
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

    private fun onDeclineSplit() {
        // 온보딩은 쪼개기가 본 작업이라 건너뛸 대상이 없다(UI도 버튼을 안 그린다).
        if (currentState.onboarding) return
        dispatch(ChatContract.Event.SplitSkipped)
        viewModelScope.launch { resolveEntry() }
    }

    private fun onThumbsUp(id: String) {
        val turningOn = id !in currentState.thumbsUpIds
        dispatch(ChatContract.Event.ThumbsUpToggled(id))
        if (turningOn) analyticsHelper.logEvent(EVENT_THUMBS_UP)
    }

    /**
     * `content`는 서버가 빈 값을 거절해 사유 라벨로 폴백한다. `sessionId`는 **서버 AI 세션 id** —
     * 클라이언트가 만든 uuid면 `404 ai session not found`(AI 턴 전이면 null, 서버가 수용).
     */
    private fun onSubmitReport(typeIndex: Int, detailText: String?) {
        val s = currentState
        val targetId = s.reportTargetId ?: return
        val reportType = ReportType.entries.getOrElse(typeIndex) { ReportType.OTHER }
        val sessionText = serializeTranscript(s.messages, targetId)
        val content = detailText ?: REPORT_TYPE_OPTIONS.getOrElse(typeIndex) { "기타" }
        val sessionId = s.aiSessionId?.takeIf { it.isNotBlank() }
        dispatch(ChatContract.Event.ReportClosed)
        viewModelScope.launch {
            val ok = reportRepository.submit(sessionId, sessionText, reportType, content)
            if (ok) dispatch(ChatContract.Event.ReportSubmitted(targetId))
            val message = if (ok) REPORT_SUCCESS_MESSAGE else REPORT_FAILURE_MESSAGE
            setSideEffect(ChatContract.SideEffect.ReportDone(message))
        }
    }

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
                        // WhatNow의 wire 타입은 제목·이유·첫 걸음만 줘 carry할 서버 메타데이터가 없다.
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
                    savedTasks = if (mode == ChatMode.BrainDump) saved else emptyList(),
                ),
            )
            turnPromptAt = nowMs()
            // 온보딩은 오늘 0개에서 시작해 완주 CTA로 끝나는 자기 계약이라 재판정도 상한 갱신도 없다.
            if (!onboarding) {
                if (mode == ChatMode.Split) resolveEntry() else refreshPickLimit()
            }
        }
    }

    /** 반드시 write가 끝난 **뒤에** — 저장 안 된 할 일이 로그에만 남으면 집계가 유령을 분모에 넣는다. */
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

    /** 입력바가 닫혀 있으면 no-op — UI가 이미 막지만 옵션 칩 등 다른 경로도 이 인텐트를 태운다. */
    private fun onSend(text: String) {
        val s = currentState
        if (!s.inputEnabled) return
        when {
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

            s.mode == ChatMode.Split && s.splitTarget == null -> {
                launchWrite {
                    val id = repository.addSplitTarget(text)
                    if (id != null) {
                        analyticsHelper.logTaskCreated(
                            onboarding = s.onboarding,
                            taskId = id,
                            source = TaskSource.SplitTarget,
                            sizeAtCreation = null,
                            titleLength = text.length,
                            parentId = null,
                        )
                        if (s.onboarding) onboardingSavedCount += 1
                        dispatch(ChatContract.Event.SplitTargetCreated(id, text))
                        startSplitLedger(id, SplitTrigger.WriteFirst)
                        handleDecompose(ChatTti.SPLIT_START) {
                            repository.startDecompose(text, instruction = null)
                        }
                    } else {
                        // 정원 만석 — 생성도 쪼개기 시작도 없었으므로 그 계측·구간은 열지 않는다.
                        dispatch(ChatContract.Event.SplitTargetRejected(text))
                        resolveEntry()
                    }
                }
            }

            s.mode == ChatMode.Split && s.splitTarget != null && !s.thinking -> {
                analyticsHelper.logSplitQuestionAnswered(
                    onboarding = s.onboarding,
                    taskId = s.splitTargetId,
                    questionIndex = splitQuestionsShown,
                    // 칩 탭과 자유 입력이 같은 `Send`로 들어와 구분할 다른 표식이 없다.
                    fromOption = text in s.splitOptions,
                    elapsedMs = nowMs() - turnPromptAt,
                )
                dispatch(ChatContract.Event.SplitContinued(text))
                viewModelScope.launch {
                    // API 선택과 trace 이름은 **같은 값**에서 — 갈라지면 세션 없는 폴백이
                    // 이어가기로 기록된다.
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

    private fun onRegenerate() {
        val s = currentState
        when {
            s.mode == ChatMode.Split && s.splitTarget != null -> {
                splitRegenerated = true
                dispatch(ChatContract.Event.Regenerated)
                viewModelScope.launch {
                    val session = currentState.aiSessionId
                    handleDecompose(
                        if (session != null) ChatTti.SPLIT_CONTINUE else ChatTti.SPLIT_START,
                    ) {
                        if (session != null) repository.continueDecompose(session, REGEN_SPLIT_MESSAGE)
                        else repository.startDecompose(currentState.splitTarget.orEmpty(), instruction = null)
                    }
                }
            }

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
                // [reveal] 가드보다 앞이다 — 왕복 시간은 결과가 화면에 반영됐는지와 무관한 사실이다.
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
                            reason = r.nowTaskReason.ifBlank { CV_REASON_FALLBACK },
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
     * 횟수를 지역 변수로 세므로 반복이 `1 + `[ONBOARDING_DECOMPOSE_RETRIES]로 고정된다 — 상태를 보고
     * 재호출하면 루프가 열린다. trace와 `chat_ai_failed`는 재시도를 통틀어 **한 번만**: 둘 다 요청
     * 1건이 아니라 "이 턴"이 단위라, 중간까지 세면 온보딩 실패율이 일반 챗과 비교 불가해진다.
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

    /** 반환값 = **실제로 화면에 반영됐는가** — `_shown` 계측이 이 답을 받아야 이름과 사실이 맞다. */
    private fun reveal(mode: ChatMode, event: () -> ChatContract.Event): Boolean {
        if (currentState.mode != mode || !currentState.thinking) return false
        dispatch(event())
        // 공이 사용자에게 넘어간 시점 — 다음 행동까지의 시간은 여기부터 잰다.
        turnPromptAt = nowMs()
        return true
    }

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

    /** 분기 기준이 `items != null`이 아닌 이유: 빈 목록이 와도 화면은 질문 턴과 똑같이 보인다. */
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

    /** 요약 이벤트 하나 + 후보 수만큼의 행을 [impressionId]로 묶는다 — GA4엔 배열 파라미터가 없다. */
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

    /** [turnSeq]가 이 카드들의 값인 근거: 턴 시작 `+1` 뒤에 호출되고 reveal까지 suspend가 없다. */
    private fun List<Task>.toCards(prefix: String, turnSeq: Int): List<SuggestionCard> =
        mapIndexed { index, draft ->
            SuggestionCard(
                id = cardId(prefix, index, turnSeq),
                title = draft.title,
                memo = draft.memo,
                importance = draft.importance,
                estimateMinutes = draft.estimatedMinutes,
                order = index + 1,
                dueDate = draft.dueDate,
                dueTime = draft.dueTime,
                reminderMinutesBefore = draft.reminderMinutesBefore,
                sourceExcerpt = draft.sourceExcerpt,
            )
        }

    private fun HttpResponseStatus?.toUserMessage(): String = when {
        this == null -> "네트워크에 연결되어 있지 않아요. 연결을 확인해주세요"
        code == 429 -> "지금은 AI 사용량이 많아요. 잠시 후 다시 시도해주세요"
        code in 500..599 -> "AI가 잠시 붐비고 있어요. 잠시 후 다시 시도해주세요"
        code == 422 || code == 400 -> "요청을 처리하지 못했어요. 내용을 확인해주세요"
        code == 404 -> "대화 세션이 만료됐어요. 다시 시도해주세요"
        code == 401 || code == 403 -> "인증이 필요해요. 다시 시도해주세요"
        else -> "문제가 발생했어요. 잠시 후 다시 시도해주세요"
    }

    private fun Set<String>.toggle(id: String): Set<String> =
        if (id in this) this - id else this + id

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L

        const val EVENT_THUMBS_UP = "chat_ai_thumbs_up"

        const val REPORT_SUCCESS_MESSAGE = "신고가 접수됐어요. 소중한 의견 감사합니다"
        const val REPORT_FAILURE_MESSAGE = "전송에 실패했어요. 잠시 후 다시 시도해주세요"

        const val BD_RESULT_FALLBACK = "해야 할 일을 이렇게 정리해 봤어요."
        const val AD_RESULT_FALLBACK = "말씀하신 내용을 바탕으로 할 일을 정리했어요."
        const val SP_RESULT_FALLBACK = "아래와 같은 단계로 나눠봤어요."
        const val CV_REASON_FALLBACK = "지금 시작하기 좋은 일이에요."

        const val REGEN_SPLIT_MESSAGE = "더 잘게 쪼개주세요"
    }
}
