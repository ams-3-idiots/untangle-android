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
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.R
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatRecord
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.ReportType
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
import javax.inject.Inject

private const val ONBOARDING_TURN_RETRIES = 1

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

/** 대화 엔드포인트 턴의 TTI trace — 이름은 임시(개요 U8 미결). */
private const val TTI_TURN = "chat:turn"

private fun restoreInitialHistory(handle: SavedStateHandle): List<ChatMessage> =
    if (handle.get<Boolean>(KEY_ONBOARDING) == true) onboardingGreetingHistory() else greetingHistory()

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
     * 계측 원장 — `reduce`는 순수해야 하므로 시각은 [ChatContract.State] 밖에 둔다. 시계는
     * [System.nanoTime]: 벽시계는 시각 보정·타임존 변경에 점프하고 `SystemClock`은 JVM 유닛
     * 테스트에서 not-mocked로 던진다.
     */
    private var onboardingStartedAt: Long? = null
    private var onboardingSavedCount: Int = 0

    /**
     * 할 일을 만드는 write는 한 번에 하나 — 저장 CTA에 디바운스가 없고 상태는 write가 **반환된
     * 뒤에야** 서므로 상태만으로는 더블탭을 막을 수 없다(같은 항목이 두 벌 쓰인다).
     */
    private var writeInFlight = false

    /**
     * 복원된 일반 세션의 진입 복원(아래 init) — **온보딩 진입이 확정되면 취소한다**. 복원은
     * `homeSnapshot()` 조회를 기다렸다 `EntryResolved`를 쏘는데, 그 사이 도착한
     * `Enter(onboarding = true)`가 세운 시드를 늦게 도착한 그 이벤트가 덮는다.
     */
    private var entryRestoreJob: Job? = null

    init {
        // 관찰자가 이 핸들에 쓰기 **전에** 읽는다 — turnSeq 관찰자는 첫 방출을 곧바로 쓰므로
        // 그 뒤에 읽으면 새 VM도 복원으로 보인다.
        val restoredSession = savedStateHandle.get<Boolean>(KEY_ONBOARDING)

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
            is ChatContract.Intent.Enter -> onEnter(intent.onboarding)

            is ChatContract.Intent.SendTurn -> onSendTurn(intent.text)

            ChatContract.Intent.GoHome -> onGoHome()

            is ChatContract.Intent.ThumbsUp -> onThumbsUp(intent.id)

            is ChatContract.Intent.ReportMessage ->
                dispatch(ChatContract.Event.ReportOpened(intent.id))

            is ChatContract.Intent.SubmitReport -> onSubmitReport(intent.typeIndex, intent.detailText)

            ChatContract.Intent.DismissReport ->
                dispatch(ChatContract.Event.ReportClosed)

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
            is ChatContract.Event.EntryResolved ->
                state.copy(
                    pickTargets = event.candidates,
                    // 칩은 첫 사용자 발화 전까지만 — 저장 뒤 재조회에서 다시 뜨면 안 된다.
                    entryChips = state.history.none { it is ChatMessage.User },
                )

            is ChatContract.Event.TurnSent ->
                state.copy(
                    history = state.history + ChatMessage.User(event.text),
                    thinking = true,
                    turnSeq = state.turnSeq + 1,
                    entryChips = false,
                    splitCandidates = null,
                    options = emptyList(),
                    onboardingStuck = false,
                    resumed = false,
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
                    // 재시도가 소진된 자리 — 강제 온보딩 시트에 나가는 문을 연다.
                    onboardingStuck = state.onboarding,
                )

            // 보관된 기록이 곧 이 세션의 history다 — 인사·진입 안내는 그 앞에 얹지 않는다(진입
            // 진입 조회를 건너뛰는 이유, [onEnter]). turnSeq는 물러서지 않아야 결과 id가 재발급되지 않는다.
            is ChatContract.Event.ConversationRestored ->
                state.copy(
                    history = event.record.messages.toChatMessages(),
                    turnSeq = maxOf(state.turnSeq, event.record.turnSeq),
                    aiSessionId = event.record.sessionId,
                    resumed = true,
                )

            // 진입/리셋/프로세스 데스 공용 단일 재구성 경로 — 온보딩은 복원도 진입 조회도 타지 않는다.
            ChatContract.Event.OnboardingStarted ->
                ChatContract.State(
                    history = onboardingGreetingHistory(),
                    onboarding = true,
                    userName = state.userName,
                )

            is ChatContract.Event.ThumbsUpToggled ->
                state.copy(thumbsUpIds = state.thumbsUpIds.toggle(event.id))

            is ChatContract.Event.ReportOpened -> state.copy(reportTargetId = event.id)

            ChatContract.Event.ReportClosed -> state.copy(reportTargetId = null)

            is ChatContract.Event.ReportSubmitted ->
                state.copy(reportedIds = state.reportedIds + event.id)

            // 인사만 남기는 풀 리셋 — userName은 유지한다(관찰자는 값이 바뀔 때만 다시 방출하므로
            // 떨구면 인사가 탈개인화된 채 남는다). turnSeq 0 + 피드백 세트 클리어 = 유령 표시 없음.
            ChatContract.Event.FlowReset ->
                ChatContract.State(
                    history = greetingHistory(),
                    userName = state.userName,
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
                ).finishOnboarding()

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
                ).finishOnboarding()

            is ChatContract.Event.RestartRequested -> state.copy(restartDialog = event.visible)

            // [onRefresh]가 이미 히스토리를 인사로 되돌린 뒤다 — 그 앞에 무슨 일이 있었는지만 적는다.
            ChatContract.Event.RestartConfirmed ->
                state.copy(
                    restartDialog = false,
                    entryChips = true,
                    history = listOf(ChatMessage.System(RESTART_NOTICE)) + state.history,
                )
        }

    private fun onEnter(onboarding: Boolean) {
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
        // 안내가 대화 뒤에 다시 붙는다.
        if (currentState.history.toRecordMessages().isNotEmpty()) return
        dispatch(ChatContract.Event.FlowReset)
        entryRestoreJob = viewModelScope.launch { restoreConversation() }
    }

    /** 보관된 기록이 있으면 그것으로 잇고, 없을 때만 진입 상태를 세운다. */
    private suspend fun restoreConversation() {
        val record = repository.loadConversation()?.takeIf { it.messages.isNotEmpty() }
        if (record == null) {
            resolveEntry()
            return
        }
        dispatch(ChatContract.Event.ConversationRestored(record))
    }

    /**
     * 지우는 것이 아니라 옮기는 것이다 — 옛 세션과 그 기록은 DB에 남고 "지금 세션" 포인터만 비워,
     * 다음 전송이 만드는 새 세션 아래에 새 기록이 쌓인다. 온보딩은 1회 세션이라 옮겨 갈 곳이 없다.
     */
    private fun onRefresh() {
        if (currentState.thinking || currentState.onboarding) return
        dispatch(ChatContract.Event.FlowReset)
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
     * 복원·진입 조회는 히스토리를 다시 세우므로 먼저 보낸 턴 위에 늦게 착지하면 그 발화를 지운다.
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
        val onboarding = state.onboarding
        launchWrite {
            repository.applyTurn(sessionId, emptyList(), picked.map { it.toTask() })
            if (onboarding) onboardingSavedCount += picked.size
            dispatch(ChatContract.Event.DumpCardSaved(cardId))
            analyticsHelper.logChatCardSaved(
                onboarding = onboarding,
                cardType = CardType.Dump,
                offeredCount = card.items.size,
                savedCount = picked.size,
            )
            picked.forEach { item ->
                analyticsHelper.logTaskCreated(
                    onboarding = onboarding,
                    taskId = item.id,
                    source = CardType.Dump,
                    sizeAtCreation = item.estimatedMinutes,
                    titleLength = item.title.length,
                    parentId = null,
                )
            }
            // 온보딩은 첫 저장으로 끝난다 — 완주 문구 뒤에 AI 턴을 더 얹지 않는다.
            if (!onboarding) onSendTurn(dumpSavedText(picked.map { it.title }))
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
        val onboarding = state.onboarding
        launchWrite {
            repository.applyTurn(sessionId, emptyList(), listOf(card.toTask()))
            // 스냅샷 반영은 제목·메모까지만 쓴다 — 수정 시트가 고친 두 축은 따로 착지시킨다.
            repository.setEstimateAndReminder(
                id = card.parent.id,
                estimatedMinutes = card.parent.estimatedMinutes,
                remindAt = card.parent.remindAt,
            )
            // 반영이 만든 행은 전부 active다 — 체크된 채 저장된 단계만 뒤이어 완료로 돌린다.
            repository.markDone(card.subtasks.filter { it.isDone }.map { it.id })
            if (onboarding) onboardingSavedCount += 1 + card.subtasks.size
            dispatch(ChatContract.Event.SplitCardSaved(cardId))
            analyticsHelper.logChatCardSaved(
                onboarding = onboarding,
                cardType = CardType.Split,
                offeredCount = card.subtasks.size,
                savedCount = card.subtasks.size,
            )
            analyticsHelper.logTaskSplitSaved(
                onboarding = onboarding,
                taskId = card.parent.id,
                subtaskCount = card.subtasks.size,
                regenerated = card.regenerated,
            )
            // 부모는 세지 않는다 — 쪼갤 대상은 이미 기기에 있던 행일 수 있고 반영은 그 둘을 가르지
            // 않는다. 없는 생성을 지어내느니 `task_split_saved.task_id`가 부모를 가리키게 둔다.
            card.subtasks.forEach { subtask ->
                analyticsHelper.logTaskCreated(
                    onboarding = onboarding,
                    taskId = subtask.id,
                    source = CardType.Split,
                    sizeAtCreation = null,
                    titleLength = subtask.title.length,
                    parentId = card.parent.id,
                )
            }
            if (!onboarding) onSendTurn(dumpSavedText(listOf(card.parent.title)))
        }
    }

    private suspend fun resolveEntry() {
        dispatch(ChatContract.Event.EntryResolved(repository.homeSnapshot().activeTasks))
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

    private fun enterOnboarding() {
        entryRestoreJob?.cancel()
        savedStateHandle[KEY_ONBOARDING] = true
        dispatch(ChatContract.Event.OnboardingStarted)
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

    /**
     * 재시도 횟수는 지역 변수가 고정한다 — 상태를 보고 재호출하면 리듀서 왕복 어딘가에서 루프가
     * 열린다. trace와 `chat_ai_failed`는 재시도를 통틀어 **최종 1회**: 뜻이 "요청 1건"이 아니라
     * "이 턴이 실패했다"라, 중간까지 세면 온보딩 실패율이 일반 챗과 비교 불가해진다.
     */
    private fun onSendTurn(text: String) {
        if (text.isBlank() || currentState.thinking) return
        val onboarding = currentState.onboarding
        viewModelScope.launch {
            dispatch(ChatContract.Event.TurnSent(text))
            analyticsHelper.logChatTurnSent(
                onboarding = onboarding,
                // 리듀서가 올린 뒤의 값 = 이 턴의 번호(1부터). 대화를 갈아 끼우면 0으로 돌아간다.
                turnIndex = currentState.turnSeq,
                textLength = text.length,
            )
            tti.start(TTI_TURN)
            val sessionId = currentState.aiSessionId ?: when (val opened = repository.createSession()) {
                is ChatOutcome.Success -> opened.value
                is ChatOutcome.Failure -> {
                    failTurn(opened, onboarding, sessionExpired = false)
                    return@launch
                }
            }
            // 스냅샷은 전송 **순간에** 뜬다 — 대기 중 사용자가 바꾼 내용을 싣기 위해서다.
            val sent = repository.sessionTasks()
            var retriesLeft = if (onboarding) ONBOARDING_TURN_RETRIES else 0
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
                        tti.end(TTI_TURN, TtiOutcome.SUCCESS)
                        return@launch
                    }
                    is ChatOutcome.Failure -> {
                        if (retriesLeft > 0) {
                            retriesLeft--
                            attempt++
                            tti.stage(
                                TTI_TURN,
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
        analyticsHelper.logChatAiFailed(onboarding = onboarding, status = failure.status)
        setSideEffect(ChatContract.SideEffect.ShowMessage(failure.toUserMessage()))
        tti.end(TTI_TURN, TtiOutcome.FAILURE)
    }

    private fun nowMs(): Long = System.nanoTime() / NANOS_PER_MILLI

    private fun elapsedSince(startedAt: Long?): Long? = startedAt?.let { nowMs() - it }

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
    }
}

/**
 * 온보딩은 첫 저장으로 끝난다 — 완주 문구를 남기고 [ChatContract.State.homeCtaVisible]·입력 잠금을
 * 켠다. 두 번째 저장이 문구를 다시 얹지 않도록 완주 여부를 먼저 본다.
 */
private fun ChatContract.State.finishOnboarding(): ChatContract.State =
    if (!onboarding || onboardingDone) {
        this
    } else {
        copy(
            onboardingDone = true,
            history = history + ChatMessage.Ai(ONB_DONE_ID, ONB_DONE_TEXT),
        )
    }
