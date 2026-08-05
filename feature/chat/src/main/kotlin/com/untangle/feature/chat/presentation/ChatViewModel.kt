package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiOutcome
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

/**
 * 이 플래그가 없으면 새로운 락이 생긴다 — 진입 시 기록하는 완료 플래그가 착지하기 전에 프로세스가
 * 죽으면 게이트는 여전히 시트를 강제하는데, `ChatSheet`의 `rememberSaveable initialized` 가드는
 * 복원되어 `Enter`를 다시 쏘지 않는다 → 온보딩 시드가 없는 dismiss 불가 시트만 남는다.
 */
private const val KEY_ONBOARDING = "chat.onboarding"

/**
 * 턴 시퀀스를 함께 저장해야 복원이 **fresh** 결과 id를 이어 발급한다 — 복원된 스크롤백엔 죽기 전
 * `"bd_result#n"` 버블이 남아 있어, 0부터 다시 세면 새 턴이 그 id를 재사용한다(신고가 두 줄을 지목).
 */
private const val KEY_TURN_SEQ = "chat.turn_seq"

/**
 * fresh open·decode 실패는 인사 시드(빈 화면 금지). 온보딩 세션은 JSON을 읽지 않는다 — 항상
 * [ChatContract.Event.OnboardingStarted]가 순수 재구성한다.
 */
private fun restoreInitialHistory(handle: SavedStateHandle): List<ChatMessage> {
    if (handle.get<Boolean>(KEY_ONBOARDING) == true) return onboardingGreetingHistory()
    val restored = handle.get<String>(KEY_HISTORY)?.let { json ->
        runCatching { Json.decodeFromString<List<ChatMessage>>(json) }.getOrNull()
    }
    return restored?.takeIf { it.isNotEmpty() } ?: greetingHistory()
}

/**
 * 이름이 곧 콘솔 지표 키다. 측정 구간 = 사용자 입력이 AI 턴을 시작한 순간 → 결과가 상태로 반영돼
 * 다시 입력 가능해진 순간(픽셀 draw가 아니라 **ViewModel 상태 방출** 기준).
 *
 * 쪼개기의 분리 축은 **요청 종류**다 — 이름은 추적을 **열 때** 정해져야 하므로(Firebase `Trace`
 * 이름은 생성 시 고정) 응답 모양(되묻는 질문이냐 단계 목록이냐)은 축이 될 수 없다.
 */
private object ChatTti {
    const val BRAIN_DUMP = "chat:brain_dump"

    // 도달 경로 없음 — 4모드 칩이 은퇴해 QuickAdd·WhatNow로 들어갈 방법이 없다. 콘솔에서 이 두
    // 지표는 영원히 비어 있다(핸들러·서버 API는 살아 있어 진입점이 돌아오면 그대로 발화한다).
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

    /**
     * 계측 원장은 [ChatContract.State] 밖에 둔다 — `reduce`는 순수해야 하는데 시각·UUID는 순수하지
     * 않다. 프로세스 데스에도 저장하지 않는다(복원되면 옛 시각으로 잰 구간이 나온다). 시계가
     * [System.nanoTime]인 이유: 벽시계는 시각 보정에 점프하고 `SystemClock`은 JVM 테스트에서 던진다.
     */
    private var turnPromptAt: Long = nowMs()
    private var splitStartedAt: Long? = null
    private var splitTaskId: String? = null

    /**
     * **뜬** 질문 수(= 화면에 있는 질문의 번호). 질문·답변 이벤트가 이 한 값을 함께 읽어 조인된다 —
     * 답한 횟수를 따로 세면 [다시 쪼개기]가 낀 대화에서 같은 번호가 두 질문을 가리킨다.
     */
    private var splitQuestionsShown: Int = 0
    private var splitRegenerated: Boolean = false
    private var onboardingStartedAt: Long? = null
    private var onboardingSavedCount: Int = 0

    /**
     * write는 한 번에 하나 — CTA에 디바운스가 없고 [ChatContract.State.committed]·`splitTarget`은
     * write가 **반환된 뒤에야** 서므로 상태만으로는 더블탭을 막을 수 없다(같은 항목이 두 벌 쓰인다).
     */
    private var writeInFlight = false

    init {
        // 상태 전이(false→true) 한 지점에서 잡으면 진입 판정·칩 탭·저장 직후 어느 경로로 떠도
        // 정확히 한 번씩 기록된다.
        viewModelScope.launch {
            var wasVisible = false
            uiState.collect { state ->
                val visible = state.splitPickVisible
                if (visible && !wasVisible) logCandidateExposure(state)
                wasVisible = visible
            }
        }

        // live 세그먼트는 파생이라 저장하지 않는다.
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

        // 프로세스 데스 후 재생성엔 `ChatSheet`의 rememberSaveable 가드 때문에 Enter가 오지 않는다 —
        // 기록된 플래그로 온보딩 재구성을 다시 태우고,
        if (savedStateHandle.get<Boolean>(KEY_ONBOARDING) == true) {
            enterOnboarding()
        } else if (savedStateHandle.get<String>(KEY_HISTORY) != null) {
            // 일반 세션은 진입 판정을 다시 세운다. 없으면 entry·pickLimit·pickTargets가 기본값
            // (정책 미개입·상한 3·입력바 열림)으로 돌아가 정원이 찬 날에도 세 개를 더 담을 수 있다.
            viewModelScope.launch { resolveEntry() }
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
                    // 세우므로 꼬리가 같다 — 그대로 붙이면 같은 버블이 두 번 보인다(세션 중 재판정은
                    // 사이에 유저 턴·결과 카드가 끼어 꼬리가 다르다).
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

            // 모든 fresh-State 분기의 승계 규율: turnSeq·피드백 세트·userName·onboarding·entry·
            // pickLimit·pickTargets를 반드시 실어 나른다 — 빠뜨리면 이름·온보딩 세션·피드백 표시가
            // 조용히 사라지고, 리셋된 카운터는 결과 id를 재발급하며, pickTargets를 날리면 [쪼개기]
            // 칩 경로에서 대상 선택 카드가 빈 채로 열린다. 모드 전환은 AI 턴이 아니라 +1 없음.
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

            // chipEntered = false — 적은 대상은 얼린 user echo로 남아 파생 echo가 또 그려지지 않게.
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

                // 두 번째 이후 턴: 직전 교환을 얼려 위에 남긴다 — copy로 userText만 덮으면 이어지는
                // ThinkingStarted가 결과를 지워 직전 교환이 통째로 사라진다.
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
                    turnSeq = state.turnSeq + 1,
                    cardDrafts = emptyMap(),
                    detailCardId = null,
                )

            // 상한을 넘는 체크는 상태를 바꾸지 않고 pickLimitHit만 세워 카드 내 캡션으로 안내한다.
            is ChatContract.Event.CardToggled -> when {
                event.id in state.checkedCardIds ->
                    state.copy(checkedCardIds = state.checkedCardIds - event.id, pickLimitHit = false)
                state.checkedCardIds.size >= state.pickLimit ->
                    state.copy(pickLimitHit = true)
                else ->
                    state.copy(checkedCardIds = state.checkedCardIds + event.id, pickLimitHit = false)
            }

            // userName만 유지하고 나머지는 기본값 — turnSeq 0 리셋은 피드백 세트도 함께 비워
            // 재사용될 id에 유령 표시가 남지 않는다.
            ChatContract.Event.OnboardingStarted ->
                ChatContract.State(
                    history = onboardingGreetingHistory(),
                    mode = ChatMode.BrainDump,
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

            // userName은 유지한다 — onEnter가 매 오픈 이것을 dispatch하므로 떨구면 이름 Flow가
            // 재방출될 때까지 인사가 잠깐 탈개인화된다.
            ChatContract.Event.FlowReset ->
                ChatContract.State(
                    history = greetingHistory(),
                    userName = state.userName,
                )

            // BD/AD/CV는 뒤따르는 TurnSubmitted가 turnSeq를 한 번 더 올리지만, 단조 증가 카운터라
            // 값이 건너뛰어도 무방하다.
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

            // 인디케이터만 내린다 — 메시지·Split 대상은 유지되어 재시도할 수 있다.
            ChatContract.Event.AiFailed -> state.copy(thinking = false)

            is ChatContract.Event.Committed ->
                state.copy(
                    committed = true,
                    savedCount = event.count,
                    savedTitle = event.title,
                    savedTasks = event.savedTasks,
                    // BD 외 모드는 빈 리스트라 옛 후보도 함께 비워진다 — 저장으로 상황이 바뀌었으니
                    // 재판정이 다시 채운다.
                    pickTargets = event.savedTasks,
                    detailCardId = null,
                )

            is ChatContract.Event.UserNameChanged -> state.copy(userName = event.name)
        }

    /** 진입 우선순위 `onboarding` > [itemId] > [startMode], 그 외는 [resolveEntry]가 정한다. */
    private fun onEnter(itemId: String?, onboarding: Boolean, startMode: ChatStartMode?) {
        // 오버레이 VM은 시트 close를 넘어 살아남는다 — 직전 오픈에서 결과를 못 보고 나간 턴을 여기서
        // BOUNCE로 회수하지 않으면 다음 오픈의 턴 시간에 섞인다.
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
     * 진입 직후와 저장/스킵 직후가 **이 한 함수**를 공유해 안내가 갈라지지 않는다. [startMode]는
     * 판정을 [ChatEntry.Standard]로 눌러 그 진입 계약을 지키되 **정원이 찬 날엔 판정이 이긴다** —
     * 그러지 않으면 담을 자리가 없는 날에도 BD가 열려 정원 밖 저장 경로가 생긴다.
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
        // 판정에 양보한 경우엔 이 dispatch도 반드시 함께 막는다 — BD가 방금 세운 모드를 덮어써
        // 차단이 무효가 된다.
        if (honorStartMode) startMode?.let { dispatch(ChatContract.Event.ModeSelected(it.toChatMode())) }
        turnPromptAt = nowMs()
    }

    /**
     * [resolveEntry]로 흐름을 끊지 않는 이유 — 쏟아내기 저장은 쪼개기 질문으로 이어지는 자기 계약이
     * 있어 재판정이 그 대화를 갈아엎는다. 정원은 지키되 대화는 그대로 둔다.
     */
    private suspend fun refreshPickLimit() {
        dispatch(ChatContract.Event.PickLimitRefreshed(repository.homeSnapshot().pickLimit()))
    }

    /** 해제는 `finally`라 취소·예외에도 [writeInFlight]가 잠기지 않는다. */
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

    /** 명시 `when` — 진입 키가 늘면 조용한 누락 대신 컴파일 에러가 된다. */
    private fun ChatStartMode.toChatMode(): ChatMode = when (this) {
        ChatStartMode.BRAIN_DUMP -> ChatMode.BrainDump
    }

    /**
     * 완료 플래그를 **여기서** 쓴다 — 이 write가 "강제를 이번 세션으로 소진"하는 지점이다. 게이트
     * pending은 곧 false로 흐르지만 app의 `onboardingSheetHeldOpen` 래치가 이번 세션을 끝까지 잡아
     * 두고, 다음 실행부터는 홈 직행이라 AI 호출이 계속 실패해도 dismiss 불가 시트에 갇히지 않는다.
     * Fire-and-forget인 이유: prefs 기록 실패가 대화를 막아선 안 되고, 최악은 한 번 더 강제되는 것뿐.
     */
    private fun enterOnboarding() {
        savedStateHandle[KEY_ONBOARDING] = true
        dispatch(ChatContract.Event.OnboardingStarted)
        resetSplitLedger()
        turnPromptAt = nowMs()
        onboardingStartedAt = nowMs()
        onboardingSavedCount = 0
        // 프로세스 데스 복원도 이 경로로 와 한 번 더 기록된다 — 사람 수는 BigQuery에서 distinct로 센다.
        analyticsHelper.logOnboardingChatEntered()
        viewModelScope.launch { runCatchingCancellable { repository.setOnboardingChatDone() } }
    }

    /** 완료 플래그([enterOnboarding])는 "한 번 열었다"는 뜻이라 완주를 세지 못한다. */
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
            // 떠날 때 화면에 있던 질문 번호 — 그 index의 답변 행이 없다는 사실이 곧 이탈 지점이다.
            lastQuestionIndex = splitQuestionsShown,
            sawResult = state.resultVisible && state.resultCards.isNotEmpty(),
            elapsedMs = nowMs() - startedAt,
        )
        resetSplitLedger()
    }

    /**
     * `addSplitTarget`을 부르지 않는다 — 이미 Room에 있는 task라 재add는 중복 저장이다.
     * `echoTitle = true`인 이유: 고른 제목이 말풍선으로 남지 않으면 골라도 대화에 흔적이 없다.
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

    /** 온보딩은 쪼개기 1회가 필수라 버튼 미렌더 + 여기서 한 번 더 가드한다. */
    private fun onDeclineSplit() {
        if (currentState.onboarding) return
        dispatch(ChatContract.Event.SplitSkipped)
        viewModelScope.launch { resolveEntry() }
    }

    /** analytics는 **켤 때만** 기록한다(해제 제외). */
    private fun onThumbsUp(id: String) {
        val turningOn = id !in currentState.thumbsUpIds
        dispatch(ChatContract.Event.ThumbsUpToggled(id))
        if (turningOn) analyticsHelper.logEvent(EVENT_THUMBS_UP)
    }

    /**
     * `content`는 non-blank 필수라 사용자 detail이 없으면 사유 라벨로 폴백한다(서버가 빈 값 거절).
     * `sessionId`는 **서버 AI 세션 id** — 다른 값을 보내면 백엔드가 `404 ai session not found`로
     * 모든 신고를 거절한다(AI 턴 전이면 null이고 서버가 수용). 접수됐을 때만 완료 표시를 마킹한다.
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
                        // WhatNow의 wire 타입은 제목·이유·첫 걸음만 줘 실어 올 서버 값이 없다.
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
                    // 사용자가 고친 값은 draft에서, AI 메타데이터는 카드 원본에서 — 후자는 편집
                    // 표면이 없어 draft에 존재하지 않는다.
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
            // 온보딩 완료 플래그는 [enterOnboarding] 한 지점에서만 쓴다 — 여기서 쓰지 않는다.
            dispatch(
                ChatContract.Event.Committed(
                    count = items.size,
                    title = savedTitle,
                    // BD만 저장 결과를 split-pick 후보로 쓴다 — 타 모드는 기존 상태 유지.
                    savedTasks = if (mode == ChatMode.BrainDump) saved else emptyList(),
                ),
            )
            turnPromptAt = nowMs()
            // 저장은 어느 모드든 오늘 개수를 바꾼다. 쪼개기 저장은 한 단계가 끝난 것이라 재판정이
            // 다음 안내까지 붙이고, 그 외에는 대화를 끊지 않고 상한만 다시 잰다. 온보딩은 오늘
            // 0개에서 시작해 완주 CTA로 끝나는 자기 계약이라 둘 다 하지 않는다.
            if (!onboarding) {
                if (mode == ChatMode.Split) resolveEntry() else refreshPickLimit()
            }
        }
    }

    /**
     * 반드시 write가 끝난 **뒤에** 부른다 — 저장되지 않은 할 일이 로그에만 존재하면 이후 어떤
     * 집계도 그 유령을 분모에 넣는다.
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
     * 입력바가 닫혀 있으면 no-op — UI가 이미 막지만 옵션 칩 같은 다른 경로도 같은 인텐트를 태우므로
     * 상태 판단은 여기 한 곳에서 끝낸다.
     */
    private fun onSend(text: String) {
        val s = currentState
        if (!s.inputEnabled) return
        when {
            // 온보딩 쪼개기 질문 단계에선 자유 입력으로 새 BD를 시작하지 않는다(선택 카드로만 진행;
            // 일반 챗의 같은 단계는 아래 committed 분기가 허용한다).
            s.onboarding && s.committed && s.mode == ChatMode.BrainDump && s.savedTasks.isNotEmpty() -> Unit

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
                            // 사용자가 적은 대상엔 예상 시간이 없다(AI 카드에만 있다).
                            sizeAtCreation = null,
                            titleLength = text.length,
                            parentId = null,
                        )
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
                    // 서버가 준 선택지와 글자까지 같으면 칩 탭으로 본다 — 두 경로가 같은 `Send`로
                    // 들어와 구분할 표식이 없고, 같은 문장을 직접 친 경우도 의미상 같은 답이다.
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

            // 마지막 dump 텍스트를 캡처해 아래 세그먼트에서 자동 재실행 — 재타이핑 불필요.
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
                // [reveal] 가드보다 **앞** — 응답이 도착한 것과 화면에 반영된 것은 다른 사실이다.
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
                // [reveal]이 결과를 떨궈도 닫는다 — AI 턴 자체는 끝났다.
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

    private suspend fun handleDecompose(
        trace: String,
        call: suspend () -> ChatOutcome<DecomposeResult>,
    ) {
        tti.start(trace)
        when (val outcome = call()) {
            is ChatOutcome.Success -> {
                val r = outcome.value
                // items == null → 질문 턴. firstStep은 단계 앞에 붙어 담기의 첫 하위작업이 된다.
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
            }
            is ChatOutcome.Failure -> {
                failAi(ChatMode.Split, outcome.status)
                tti.end(trace, TtiOutcome.FAILURE)
            }
        }
    }

    /**
     * await 중 모드 전환·리셋이 stale 결과를 흘리지 못하게 막는다. 반환값은 **실제로 화면에
     * 반영됐는가** — `_shown` 계측이 이 답을 받아야 이름과 사실이 어긋나지 않는다.
     */
    private fun reveal(mode: ChatMode, event: () -> ChatContract.Event): Boolean {
        if (currentState.mode != mode || !currentState.thinking) return false
        dispatch(event())
        // 공이 사용자에게 넘어갔다 — 다음 행동까지의 시간은 여기부터 잰다.
        turnPromptAt = nowMs()
        return true
    }

    /** [reveal]과 같은 가드를 받는다. */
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
     * 분기 기준이 `items != null`이 아니라 **그려진 카드 수**인 이유 — 빈 목록이 와도 화면은 질문
     * 턴과 똑같이 보이므로, 화면이 쓰는 판정을 그대로 써야 로그가 화면과 갈리지 않는다.
     * 재시도(503/타임아웃)는 repository 안에서 끝나 여기까지 한 번만 온다.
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
     * [turnSeq]는 호출부의 `currentState.turnSeq` — 모든 AI 호출은 턴 시작 이벤트가 `+1`을
     * dispatch한 **뒤에** 뜨고 읽기~reveal 사이 suspend가 없어, 정확히 이 카드들의 턴 값이다.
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
                // 편집 표면 없는 서버 값 carry — [onCommit]이 draft 편집값과 합쳐 저장한다.
                dueDate = draft.dueDate,
                dueTime = draft.dueTime,
                reminderMinutesBefore = draft.reminderMinutesBefore,
                sourceExcerpt = draft.sourceExcerpt,
            )
        }

    /** 분기는 `HttpResponseStatus?.wireName()`과 lock-step — 한쪽만 고치면 화면과 로그가 갈린다. */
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

        /** 심볼이 아니라 이 문자열이 계약 — 리포트에 그대로 실린다. */
        const val EVENT_THUMBS_UP = "chat_ai_thumbs_up"

        const val REPORT_SUCCESS_MESSAGE = "신고가 접수됐어요. 소중한 의견 감사합니다"
        const val REPORT_FAILURE_MESSAGE = "전송에 실패했어요. 잠시 후 다시 시도해주세요"

        /** 서버가 빈 assistantText를 줬을 때의 결과 버블 폴백. */
        const val BD_RESULT_FALLBACK = "해야 할 일을 이렇게 정리해 봤어요."
        const val AD_RESULT_FALLBACK = "말씀하신 내용을 바탕으로 할 일을 정리했어요."
        const val SP_RESULT_FALLBACK = "아래와 같은 단계로 나눠봤어요."
        const val CV_REASON_FALLBACK = "지금 시작하기 좋은 일이에요."

        const val REGEN_SPLIT_MESSAGE = "더 잘게 쪼개주세요"
    }
}
