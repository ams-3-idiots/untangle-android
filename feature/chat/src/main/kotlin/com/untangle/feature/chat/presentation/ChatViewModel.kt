package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiOutcome
import com.untangle.core.analytics.tti.TtiStage
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.core.navigation.ChatStartMode
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.R
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatRecord
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.Importance
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.TurnOutcome
import com.untangle.feature.chat.domain.model.appliedTasks
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

private const val ONBOARDING_DECOMPOSE_RETRIES = 1

/**
 * 3상태다: `null` = 이 핸들로 진입한 적이 없다(곧 `Enter`가 온다) · `true` = 온보딩 · `false` =
 * 일반 진입을 이미 했다(프로세스 데스 복원 — [com.untangle.feature.chat.ChatSheet]의
 * `rememberSaveable initialized` 가드도 함께 복원돼 `Enter`가 다시 오지 않는다).
 *
 * `true`가 필요한 이유: 온보딩 진입이 기록하는 완료 플래그가 착지하기 전에 프로세스가 죽으면 게이트는
 * 여전히 시트를 강제하는데 `Enter`는 오지 않아, 온보딩 시드가 없는 dismiss 불가 시트만 남는다.
 */
private const val KEY_ONBOARDING = "chat.onboarding"

/**
 * 프로세스 데스 복원이 **fresh** 결과 id를 이어 발급하게 한다: 복원된 스크롤백엔 죽기 전
 * `"turn#n"` 버블이 남아 있어, 카운터를 0부터 다시 세면 새 턴이 그 id를 재사용한다(신고가 두 줄을
 * 대상으로 지목).
 */
private const val KEY_TURN_SEQ = "chat.turn_seq"

private fun restoreInitialHistory(handle: SavedStateHandle): List<ChatMessage> =
    if (handle.get<Boolean>(KEY_ONBOARDING) == true) onboardingGreetingHistory() else greetingHistory()

/**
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

    /** 대화 엔드포인트 턴 — 이름은 임시(개요 U8 미결). */
    const val TURN = "chat:turn"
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
     * 계측 원장 — `reduce`는 순수해야 하므로 시각·UUID는 [ChatContract.State] 밖에 둔다. 시계는
     * [System.nanoTime]: 벽시계는 시각 보정·타임존 변경에 점프하고 `SystemClock`은 JVM 유닛
     * 테스트에서 not-mocked로 던진다.
     */
    private var turnPromptAt: Long = nowMs()
    private var splitStartedAt: Long? = null
    private var splitTaskId: String? = null

    /**
     * 지금까지 **뜬** 질문 수 = 화면에 있는 질문의 번호. 질문 이벤트와 답변 이벤트가 이 한 값을 함께
     * 읽어 `(task_id, question_index)`로 조인된다 — 답한 횟수를 세면 [다시 쪼개기]가 낀 대화에서 같은
     * 번호가 두 질문을 가리킨다.
     */
    private var splitQuestionsShown: Int = 0
    private var splitRegenerated: Boolean = false
    private var onboardingStartedAt: Long? = null
    private var onboardingSavedCount: Int = 0

    /**
     * 할 일을 만드는 write는 한 번에 하나 — 저장 CTA·전송 버튼에 디바운스가 없고 상태는 write가
     * **반환된 뒤에야** 서므로 상태만으로는 더블탭을 막을 수 없다(같은 항목이 두 벌 쓰인다).
     */
    private var writeInFlight = false

    /**
     * 복원된 일반 세션의 진입 재판정(아래 init) — **온보딩 진입이 확정되면 취소한다**. 판정은
     * `homeSnapshot()` 조회를 기다렸다 `EntryResolved`를 쏘는데, 그 사이 도착한
     * `Enter(onboarding = true)`가 세운 시드를 늦게 도착한 판정이 덮는다.
     */
    private var entryRestoreJob: Job? = null

    init {
        // 관찰자가 이 핸들에 쓰기 **전에** 읽는다 — turnSeq 관찰자는 첫 방출을 곧바로 쓰므로
        // 그 뒤에 읽으면 새 VM도 복원으로 보인다.
        val restoredSession = savedStateHandle.get<Boolean>(KEY_ONBOARDING)

        viewModelScope.launch {
            var wasVisible = false
            uiState.collect { state ->
                val visible = state.splitPickVisible
                if (visible && !wasVisible) logCandidateExposure(state)
                wasVisible = visible
            }
        }

        viewModelScope.launch {
            uiState.map { it.turnSeq }.distinctUntilChanged().collect { turnSeq ->
                savedStateHandle[KEY_TURN_SEQ] = turnSeq
            }
        }

        // 기록은 세션 아래에 쌓인다 — 세션이 서기 전엔 실을 곳이 없다. 온보딩은 1회 세션이라
        // 보관하지 않는다.
        viewModelScope.launch {
            uiState.map { Triple(it.aiSessionId, it.turnSeq, it.history.toRecordMessages()) }
                .distinctUntilChanged()
                .collect { (sessionId, turnSeq, messages) ->
                    if (sessionId != null && !currentState.onboarding) {
                        repository.saveConversation(ChatRecord(sessionId, turnSeq, messages))
                    }
                }
        }

        viewModelScope.launch {
            repository.observeUserName().collect { name ->
                dispatch(ChatContract.Event.UserNameChanged(name))
            }
        }

        when (restoredSession) {
            true -> enterOnboarding()
            false -> entryRestoreJob = viewModelScope.launch { restoreConversation() }
            null -> Unit
        }
    }

    override fun handleIntent(intent: ChatContract.Intent) {
        when (intent) {
            is ChatContract.Intent.Enter -> onEnter(intent.itemId, intent.onboarding, intent.startMode)

            is ChatContract.Intent.SelectMode ->
                dispatch(ChatContract.Event.ModeSelected(intent.mode))

            is ChatContract.Intent.Send -> onSend(intent.text)

            is ChatContract.Intent.SendTurn -> onSendTurn(intent.text)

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

            ChatContract.Intent.Refresh -> onRefresh()

            is ChatContract.Intent.TapDumpChip ->
                dispatch(
                    ChatContract.Event.DumpChipTapped(
                        DUMP_INTROS.getOrElse(intent.introIndex) { DUMP_INTROS.first() },
                    ),
                )

            ChatContract.Intent.TapSplitChip -> viewModelScope.launch {
                dispatch(ChatContract.Event.SplitChipTapped(repository.homeSnapshot().activeTasks))
            }

            is ChatContract.Intent.EnterSplitTarget -> onEnterSplitTarget(intent.itemId)

            is ChatContract.Intent.ToggleDumpItem ->
                dispatch(ChatContract.Event.DumpItemToggled(intent.cardId, intent.taskId))

            is ChatContract.Intent.SaveDumpCard -> onSaveDumpCard(intent.cardId)

            is ChatContract.Intent.RegenerateSplit -> onRegenerateSplit(intent.cardId)

            is ChatContract.Intent.EditSplitCard -> dispatch(
                ChatContract.Event.SplitCardEdited(intent.cardId, intent.parent, intent.subtasks),
            )

            is ChatContract.Intent.SaveSplitCard -> onSaveSplitCard(intent.cardId)

            ChatContract.Intent.RequestRestart ->
                dispatch(ChatContract.Event.RestartRequested(visible = true))

            ChatContract.Intent.DismissRestart ->
                dispatch(ChatContract.Event.RestartRequested(visible = false))

            ChatContract.Intent.ConfirmRestart -> onConfirmRestart()
        }
    }

    override fun reduce(state: ChatContract.State, event: ChatContract.Event): ChatContract.State =
        when (event) {
            is ChatContract.Event.EntryResolved -> {
                val frozen = state.freeze()
                val turns = entryTurns(event.entry)
                ChatContract.State(
                    // 복원은 이미 그 안내로 끝나는 history를 되살린 뒤 판정을 다시 세운다 — 그대로
                    // 붙이면 같은 버블이 두 번 보인다(세션 중 재판정은 꼬리가 달라 그대로 붙는다).
                    history = if (turns.isNotEmpty() && frozen.takeLast(turns.size) == turns) {
                        frozen
                    } else {
                        frozen + turns
                    },
                    entry = event.entry,
                    pickTargets = event.candidates,
                    // 새 경로는 진입 판정과 무관하게 인사+칩에서 시작한다 — FreshStart를 BD 모드로 넘기면
                    // 옛 activeSegment가 BD_INTRO를 한 번 더 그린다. 옛 BD 직행은 온보딩만 남는다(#309).
                    mode = ChatMode.None,
                    chipEntered = false,
                    // BD 인트로는 entryTurns가 아니라 activeSegment가 그리므로 위 꼬리 비교로는
                    // 안 걸린다 — 복원된 스크롤백이 이미 그 턴을 얼려 두고 있으면 다시 그리지 않는다.
                    introShown = frozen.any { it is ChatMessage.Ai && it.id == BD_INTRO_ID },
                    turnSeq = state.turnSeq,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                    // 복원된 세션 id·목록은 판정과 무관하다 — 빠뜨리면 프로세스 데스 뒤 첫 전송이
                    // 새 세션을 만들어 앞 대화를 모르는 AI가 답한다.
                    aiSessionId = state.aiSessionId,
                    sessionTasks = state.sessionTasks,
                    // 칩은 첫 사용자 발화 전까지만 — 저장·스킵 뒤 재판정에서 다시 뜨면 안 된다.
                    entryChips = frozen.none { it is ChatMessage.User },
                )
            }

            // Fresh-State 재구성의 승계 규율(모든 분기 공통): turnSeq·피드백 세트·userName·
            // onboarding·entry·pickTargets를 반드시 실어 나른다 — 빠뜨리면 이름·온보딩 세션·피드백
            // 표시가 조용히 사라지고 리셋된 카운터는 결과 id를 재발급하며, pickTargets를 날리면
            // [쪼개기] 칩 경로에서 대상 선택 카드가 빈 채로 열린다.
            is ChatContract.Event.ModeSelected ->
                ChatContract.State(
                    history = state.freeze(),
                    mode = event.mode,
                    chipEntered = true,
                    turnSeq = state.turnSeq,
                    entry = state.entry,
                    pickTargets = state.pickTargets,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )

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
                    pickTargets = state.pickTargets,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )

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

            is ChatContract.Event.TurnSent ->
                ChatContract.State(
                    history = state.freeze() + ChatMessage.User(event.text),
                    mode = ChatMode.None,
                    chipEntered = false,
                    thinking = true,
                    turnSeq = state.turnSeq + 1,
                    aiSessionId = state.aiSessionId,
                    sessionTasks = state.sessionTasks,
                    entry = state.entry,
                    pickTargets = state.pickTargets,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )

            is ChatContract.Event.TurnReceived -> {
                val turn = event.turn
                val answered = state.history + ChatMessage.Ai(
                    id = resultId(TURN_RESULT_BASE, state.turnSeq),
                    text = when (turn) {
                        is ChatTurn.Chat -> turn.message
                        is ChatTurn.Tasks -> turn.message
                        is ChatTurn.Unknown -> UNKNOWN_TURN_TEXT
                    },
                )
                state.copy(
                    thinking = false,
                    aiSessionId = event.sessionId,
                    sessionTasks = event.tasks,
                    options = when (turn) {
                        is ChatTurn.Chat -> turn.options
                        is ChatTurn.Tasks -> turn.options
                        is ChatTurn.Unknown -> emptyList()
                    },
                    history = when {
                        turn !is ChatTurn.Tasks -> answered
                        turn.outcome == TurnOutcome.DUMPED ->
                            answered + listOfNotNull(dumpCard(turn, state.turnSeq))
                        turn.outcome == TurnOutcome.SPLIT ->
                            answered.withSplitCard(turn, state.turnSeq)
                        else -> answered
                    },
                )
            }

            is ChatContract.Event.TurnFailed ->
                state.copy(
                    thinking = false,
                    aiSessionId = if (event.sessionExpired) null else state.aiSessionId,
                )

            // 보관된 기록이 곧 이 세션의 history다 — 인사·진입 안내는 그 앞에 얹지 않는다(진입
            // 판정을 건너뛰는 이유, [onEnter]). turnSeq는 물러서지 않아야 결과 id가 재발급되지 않는다.
            is ChatContract.Event.ConversationRestored ->
                ChatContract.State(
                    history = event.record.messages.toChatMessages(),
                    turnSeq = maxOf(state.turnSeq, event.record.turnSeq),
                    aiSessionId = event.record.sessionId,
                    entry = state.entry,
                    pickTargets = state.pickTargets,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                    resumed = true,
                )

            is ChatContract.Event.CardToggled ->
                if (event.id in state.checkedCardIds) {
                    state.copy(checkedCardIds = state.checkedCardIds - event.id)
                } else {
                    state.copy(checkedCardIds = state.checkedCardIds + event.id)
                }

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

            // 인사만 남기는 풀 리셋 — userName은 유지한다(onEnter가 매 오픈 dispatch하므로 떨구면
            // 인사가 잠깐 탈개인화된다). turnSeq 0 + 피드백 세트 클리어 = 재사용될 id에 유령 표시 없음.
            ChatContract.Event.FlowReset ->
                ChatContract.State(
                    history = greetingHistory(),
                    userName = state.userName,
                )

            // 둘 다 새 AI 턴이라 +1 — BD/AD/CV는 뒤따르는 TurnSubmitted가 한 번 더 올리지만 단조
            // 증가 카운터라 값이 건너뛰어도 무방하다.
            ChatContract.Event.Regenerated -> when (state.mode) {
                ChatMode.BrainDump, ChatMode.QuickAdd, ChatMode.WhatNow ->
                    ChatContract.State(
                        history = state.freeze(),
                        mode = state.mode,
                        chipEntered = false,
                        turnSeq = state.turnSeq + 1,
                        entry = state.entry,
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
                    checkedCardIds = event.cards.map { it.id }.toSet(),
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

            is ChatContract.Event.DumpChipTapped ->
                state.copy(
                    entryChips = false,
                    splitCandidates = null,
                    history = state.history.dropGreeting() +
                        ChatMessage.Ai(DUMP_INTRO_ID, event.intro),
                )

            is ChatContract.Event.SplitChipTapped ->
                state.copy(
                    entryChips = false,
                    splitCandidates = event.candidates,
                    history = state.history.dropGreeting() +
                        ChatMessage.Ai(SPLIT_INTRO_ID, SPLIT_INTRO_TEXT),
                )

            is ChatContract.Event.DumpItemToggled ->
                state.copy(
                    history = state.history.map { message ->
                        if (message !is ChatMessage.DumpCard || message.id != event.cardId) {
                            message
                        } else {
                            message.copy(checked = message.checked.toggle(event.taskId))
                        }
                    },
                )

            is ChatContract.Event.DumpCardSaved ->
                state.copy(
                    history = state.history.map { message ->
                        if (message is ChatMessage.DumpCard && message.id == event.cardId) {
                            message.copy(saved = true)
                        } else {
                            message
                        }
                    },
                )

            is ChatContract.Event.SplitCardEdited ->
                state.copy(
                    history = state.history.map { message ->
                        if (message is ChatMessage.SplitCard && message.id == event.cardId) {
                            message.copy(parent = event.parent, subtasks = event.subtasks)
                        } else {
                            message
                        }
                    },
                )

            is ChatContract.Event.SplitCardSaved ->
                state.copy(
                    history = state.history.map { message ->
                        if (message is ChatMessage.SplitCard && message.id == event.cardId) {
                            message.copy(saved = true)
                        } else {
                            message
                        }
                    },
                )

            is ChatContract.Event.RestartRequested -> state.copy(restartDialog = event.visible)

            // [onRefresh]가 이미 히스토리를 인사로 되돌린 뒤다 — 그 앞에 무슨 일이 있었는지만 적는다.
            ChatContract.Event.RestartConfirmed ->
                state.copy(
                    restartDialog = false,
                    entryChips = true,
                    history = listOf(ChatMessage.System(RESTART_NOTICE)) + state.history,
                )
        }

    private fun onEnter(itemId: String?, onboarding: Boolean, startMode: ChatStartMode?) {
        // 오버레이 VM은 시트 close를 넘어 살아남는다 — 직전 오픈에서 결과를 못 보고 나간 턴을 여기서
        // 회수하지 않으면 다음 오픈의 턴 시간에 섞인다.
        tti.cancelAll()
        if (onboarding) {
            enterOnboarding()
            return
        }
        // 일반 진입: 남은 온보딩 플래그를 지운다 — 이후 프로세스 데스 복원이 온보딩 경로로 새지 않게.
        savedStateHandle[KEY_ONBOARDING] = false
        // VM이 살아 있는 재진입이고 이어갈 기록이 화면에 있으면 그대로 둔다 — 리셋하면 인사와 진입
        // 안내가 대화 뒤에 다시 붙는다. itemId·startMode는 각자의 진입 계약이 있어 이보다 우선한다.
        if (itemId == null && startMode == null && currentState.history.toRecordMessages().isNotEmpty()) {
            turnPromptAt = nowMs()
            return
        }
        dispatch(ChatContract.Event.FlowReset)
        resetSplitLedger()
        turnPromptAt = nowMs()
        // 옛 4모드 분해 진입 — 개정 경로의 홈 카드 [쪼개기]는 `EnterSplitTarget`으로 간다(#309에서 삭제).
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
        entryRestoreJob = viewModelScope.launch {
            if (startMode != null) resolveEntry(startMode) else restoreConversation()
        }
    }

    /** 보관된 기록이 있으면 그것으로 잇고, 없을 때만 진입 판정을 세운다. */
    private suspend fun restoreConversation() {
        val record = repository.loadConversation()?.takeIf { it.messages.isNotEmpty() }
        if (record == null) {
            resolveEntry()
            return
        }
        dispatch(ChatContract.Event.ConversationRestored(record))
        turnPromptAt = nowMs()
    }

    /**
     * 지우는 것이 아니라 옮기는 것이다 — 옛 세션과 그 기록은 DB에 남고 "지금 세션" 포인터만 비워,
     * 다음 전송이 만드는 새 세션 아래에 새 기록이 쌓인다. 온보딩은 1회 세션이라 옮겨 갈 곳이 없다.
     */
    private fun onRefresh() {
        if (currentState.thinking || currentState.onboarding) return
        dispatch(ChatContract.Event.FlowReset)
        resetSplitLedger()
        turnPromptAt = nowMs()
        viewModelScope.launch {
            repository.startNewConversation()
            resolveEntry()
        }
    }

    /** 되돌리기 확인 — 새 대화로 옮기고, 무슨 일이 있었는지 한 줄 남긴다. */
    private fun onConfirmRestart() {
        if (currentState.thinking || currentState.onboarding) return
        onRefresh()
        dispatch(ChatContract.Event.RestartConfirmed)
    }

    /**
     * 홈 카드 [쪼개기] — 세션 유무는 [onSendTurn]이 처리한다. 진입 복원을 **기다린 뒤** 얹는다:
     * 복원·판정은 fresh-State를 세우므로 먼저 보낸 턴 위에 늦게 착지하면 그 발화를 지운다.
     */
    private fun onEnterSplitTarget(itemId: String) {
        viewModelScope.launch {
            entryRestoreJob?.join()
            val title = repository.getSplitTargetTitle(itemId) ?: return@launch
            onSendTurn(splitRequestText(title))
        }
    }

    /**
     * 체크한 것만 기기에 반영한다 — 이 카드의 항목은 서버 스냅샷에 이미 있으므로 `sent`는 비운다
     * (기준선이 비면 [ChatRepository.applyTurn]이 "대기 중 사용자가 지운 것"으로 오인하지 않는다).
     */
    private fun onSaveDumpCard(cardId: String) {
        val state = currentState
        val card = state.history.filterIsInstance<ChatMessage.DumpCard>().find { it.id == cardId }
            ?: return
        val picked = card.items.filter { it.id in card.checked }
        if (picked.isEmpty()) return
        val sessionId = state.aiSessionId ?: return
        launchWrite {
            repository.applyTurn(sessionId, emptyList(), picked.map { it.toSessionTask() })
            dispatch(ChatContract.Event.DumpCardSaved(cardId))
            onSendTurn(dumpSavedText(picked.map { it.title }))
        }
    }

    private fun onRegenerateSplit(cardId: String) {
        val card = currentState.history.filterIsInstance<ChatMessage.SplitCard>()
            .find { it.id == cardId } ?: return
        onSendTurn(regenerateSplitText(card.parent.title))
    }

    /**
     * 카드가 진실 공급원이다 — 시트가 고친 초안을 그대로 반영한다. `sent`를 비우는 이유는
     * [onSaveDumpCard]와 같다.
     */
    private fun onSaveSplitCard(cardId: String) {
        val state = currentState
        val card = state.history.filterIsInstance<ChatMessage.SplitCard>().find { it.id == cardId }
            ?: return
        val sessionId = state.aiSessionId ?: return
        launchWrite {
            repository.applyTurn(sessionId, emptyList(), listOf(card.toSessionTask()))
            // 스냅샷 반영은 제목·메모까지만 쓴다 — 수정 시트가 고친 두 축은 따로 착지시킨다.
            repository.setEstimateAndReminder(
                id = card.parent.id,
                estimatedMinutes = card.parent.estimatedMinutes,
                remindAt = card.parent.remindAt,
            )
            // 반영이 만든 행은 전부 active다 — 체크된 채 저장된 단계만 뒤이어 완료로 돌린다.
            repository.markDone(card.subtasks.filter { it.isDone }.map { it.id })
            dispatch(ChatContract.Event.SplitCardSaved(cardId))
            onSendTurn(dumpSavedText(listOf(card.parent.title)))
        }
    }

    private suspend fun resolveEntry(startMode: ChatStartMode? = null) {
        val snapshot = repository.homeSnapshot()
        dispatch(
            ChatContract.Event.EntryResolved(
                entry = if (startMode != null) ChatEntry.Standard else snapshot.toChatEntry(),
                candidates = snapshot.activeTasks,
            ),
        )
        // 위 분기와 반드시 짝으로 움직인다: 한쪽만 서면 startMode 진입이 모드 없이 열린다.
        startMode?.let { dispatch(ChatContract.Event.ModeSelected(it.toChatMode())) }
        turnPromptAt = nowMs()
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

    private fun onGoHome() {
        analyticsHelper.logOnboardingCompleted(
            savedCount = onboardingSavedCount,
            elapsedMs = elapsedSince(onboardingStartedAt),
        )
        setSideEffect(ChatContract.SideEffect.NavigateHome)
    }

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
     * `sessionId`는 **서버 AI 세션 id** — 다른 값이면 백엔드가 `404 ai session not found`라 클라이언트
     * 생성 uuid는 모든 신고를 실패시킨다(AI 턴 전이면 null, 서버 수용). 접수됐을 때만 완료 표시를
     * 남긴다 — 실패는 스낵바만이라 행이 남아 재시도할 수 있다.
     */
    private fun onSubmitReport(typeIndex: Int, detailText: String?) {
        val s = currentState
        val targetId = s.reportTargetId ?: return
        val reportType = ReportType.entries.getOrElse(typeIndex) { ReportType.OTHER }
        val sessionText = serializeTranscript(s.messages, targetId)
        val sessionId = s.aiSessionId?.takeIf { it.isNotBlank() }
        dispatch(ChatContract.Event.ReportClosed)
        viewModelScope.launch {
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
            dispatch(
                ChatContract.Event.Committed(
                    count = items.size,
                    title = savedTitle,
                    savedTasks = if (mode == ChatMode.BrainDump) saved else emptyList(),
                ),
            )
            turnPromptAt = nowMs()
            // 쪼개기 저장은 한 단계가 끝난 것이라 재판정이 다음 안내를 붙인다. 쏟아내기 저장은
            // 쪼개기 질문으로 이어지는 자기 계약이 있어 재판정이 그 대화를 갈아엎으므로 건너뛴다.
            // 온보딩은 완주 CTA로 종결되는 자기 계약이라 어느 쪽도 하지 않는다.
            if (!onboarding && mode == ChatMode.Split) resolveEntry()
        }
    }

    /**
     * 반드시 write가 끝난 **뒤에** 부른다: 저장되지 않은 할 일이 로그에만 존재하면 이후 어떤 집계도
     * 그 유령을 분모에 넣는다.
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
                }
            }

            s.mode == ChatMode.Split && s.splitTarget != null && !s.thinking -> {
                analyticsHelper.logSplitQuestionAnswered(
                    onboarding = s.onboarding,
                    taskId = s.splitTargetId,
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
     * 대화 엔드포인트 경로 — 재시도 횟수는 [handleDecompose]와 같은 규율로 지역 변수가 고정한다
     * (상태를 보고 재호출하면 리듀서 왕복 어딘가에서 루프가 열린다).
     */
    private fun onSendTurn(text: String) {
        if (text.isBlank() || currentState.thinking) return
        val onboarding = currentState.onboarding
        viewModelScope.launch {
            dispatch(ChatContract.Event.TurnSent(text))
            tti.start(ChatTti.TURN)
            val sessionId = currentState.aiSessionId ?: when (val opened = repository.createSession()) {
                is ChatOutcome.Success -> opened.value
                is ChatOutcome.Failure -> {
                    failTurn(opened, onboarding, sessionExpired = false)
                    return@launch
                }
            }
            // 스냅샷은 전송 **순간에** 뜬다 — 대기 중 사용자가 바꾼 내용을 싣기 위해서다.
            val sent = repository.sessionTasks()
            var retriesLeft = if (onboarding) ONBOARDING_DECOMPOSE_RETRIES else 0
            var attempt = 1
            while (true) {
                when (val outcome = repository.chat(sessionId, text, sent)) {
                    is ChatOutcome.Success -> {
                        val turn = outcome.value
                        val tasks = if (turn is ChatTurn.Tasks) {
                            repository.applyTurn(sessionId, sent, turn.appliedTasks())
                        } else {
                            currentState.sessionTasks
                        }
                        dispatch(ChatContract.Event.TurnReceived(turn, sessionId, tasks))
                        tti.end(ChatTti.TURN, TtiOutcome.SUCCESS)
                        return@launch
                    }
                    is ChatOutcome.Failure -> {
                        if (retriesLeft > 0) {
                            retriesLeft--
                            attempt++
                            tti.stage(
                                ChatTti.TURN,
                                TtiStage.RETRY,
                                mapOf("attempt" to attempt.toString()),
                            )
                            continue
                        }
                        failTurn(outcome, onboarding, sessionExpired = outcome.status?.code == 404)
                        return@launch
                    }
                }
            }
        }
    }

    private fun failTurn(
        failure: ChatOutcome.Failure,
        onboarding: Boolean,
        sessionExpired: Boolean,
    ) {
        dispatch(ChatContract.Event.TurnFailed(sessionExpired))
        // 사라진 것은 서버 세션뿐이다 — 포인터에 만료만 표시해 다음 턴이 새 세션을 열게 하고,
        // 기록은 그대로 둔다.
        if (sessionExpired) viewModelScope.launch { repository.expireSession() }
        analyticsHelper.logChatAiFailed(
            onboarding = onboarding,
            mode = ChatMode.None,
            status = failure.status,
        )
        setSideEffect(ChatContract.SideEffect.ShowMessage(failure.toUserMessage()))
        tti.end(ChatTti.TURN, TtiOutcome.FAILURE)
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
     * 반복은 `1 + `[ONBOARDING_DECOMPOSE_RETRIES]로 지역 변수가 고정한다 — 상태를 보고 재호출하면
     * 루프가 열린다. trace와 `chat_ai_failed`는 재시도를 통틀어 **최종 1회**: 뜻이 "요청 1건"이 아니라
     * "이 턴이 실패했다"라, 중간까지 세면 온보딩 실패율이 일반 챗과 비교 불가해진다.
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
     * 반환값은 **실제로 화면에 반영됐는가** — await 중 모드 전환/리셋이 stale 결과를 흘리지 못하게
     * 막는 가드이자, `_shown` 계측이 이름과 사실을 맞추는 근거다.
     */
    private fun reveal(mode: ChatMode, event: () -> ChatContract.Event): Boolean {
        if (currentState.mode != mode || !currentState.thinking) return false
        dispatch(event())
        // 결과가 떴다 = 공이 사용자에게 넘어갔다. 다음 행동까지의 시간은 여기부터 잰다.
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

    /**
     * 분기 기준은 `items != null`이 아니라 **그려진 카드 수**다: 빈 목록이 와도 화면은 질문 턴과
     * 똑같이 보이므로, 화면이 쓰는 판정을 그대로 써야 로그가 화면과 갈리지 않는다.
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
     * [turnSeq]는 호출부의 `currentState.turnSeq` — 모든 AI 호출은 턴 시작 이벤트가 `+1`을 dispatch한
     * **뒤에** 뜨고 읽기~reveal 사이 suspend가 없어, 정확히 이 카드들의 턴 값이다.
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
                dueDate = draft.dueDate,
                dueTime = draft.dueTime,
                reminderMinutesBefore = draft.reminderMinutesBefore,
                sourceExcerpt = draft.sourceExcerpt,
            )
        }

    private fun HttpResponseStatus?.toUserMessage(): UiText = when {
        this == null -> uiText(R.string.chat_error_offline)
        code == 429 -> uiText(R.string.chat_error_rate_limited)
        code in 500..599 -> uiText(R.string.chat_error_server_busy)
        code == 422 || code == 400 -> uiText(R.string.chat_error_bad_request)
        code == 404 -> uiText(R.string.chat_error_session_expired)
        code == 401 || code == 403 -> uiText(R.string.chat_error_unauthorized)
        else -> uiText(R.string.chat_error_unknown)
    }

    private fun ChatOutcome.Failure.toUserMessage(): UiText =
        if (quotaExceeded) uiText(R.string.chat_error_quota_exceeded) else status.toUserMessage()

    private fun Set<String>.toggle(id: String): Set<String> =
        if (id in this) this - id else this + id

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L

        /** Analytics event for a 👍 on an AI message (≤40 chars, alnum+underscore, letter-first). */
        const val EVENT_THUMBS_UP = "chat_ai_thumbs_up"

        /**
         * 서버가 빈 assistantText를 준 턴의 결과 버블 폴백. 리소스가 아닌 이유: `State.assistantText`
         * 를 거쳐 [ChatMessage.Ai]의 `text`가 되어 히스토리에 **직렬화**된다 — 옮기려면 payload가
         * 문구 대신 키를 싣도록 모델을 바꿔야 한다.
         */
        const val BD_RESULT_FALLBACK = "해야 할 일을 이렇게 정리해 봤어요."
        const val AD_RESULT_FALLBACK = "말씀하신 내용을 바탕으로 할 일을 정리했어요."
        const val SP_RESULT_FALLBACK = "아래와 같은 단계로 나눠봤어요."

        const val REGEN_SPLIT_MESSAGE = "더 잘게 쪼개주세요"
    }
}
