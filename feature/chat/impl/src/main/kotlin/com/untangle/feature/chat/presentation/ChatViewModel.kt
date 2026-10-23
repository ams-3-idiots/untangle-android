package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiOutcome
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.core.stt.VoiceFailure
import com.untangle.core.stt.SpeechRecognizer
import com.untangle.core.stt.VoiceResult
import com.untangle.feature.chat.CardField
import com.untangle.feature.chat.CardType
import com.untangle.feature.chat.ChatChip
import com.untangle.feature.chat.R
import com.untangle.feature.chat.SOURCE_FAB
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.MessageSegment
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.model.TANGLE_SKIP_ANSWER
import com.untangle.feature.chat.domain.model.TangleAnswer
import com.untangle.feature.chat.domain.model.TangleApplyResult
import com.untangle.feature.chat.domain.model.TangleInput
import com.untangle.feature.chat.domain.model.TangleTarget
import com.untangle.feature.chat.domain.model.TangleTurn
import com.untangle.feature.chat.domain.model.taskTokenMessage
import com.untangle.feature.chat.domain.model.taskTokenSegments
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import com.untangle.feature.chat.domain.repository.TangleRepository
import com.untangle.feature.chat.logChatAiFailed
import com.untangle.feature.chat.logChatAiThumbsUp
import com.untangle.feature.chat.logChatCardEdited
import com.untangle.feature.chat.logChatCardSaved
import com.untangle.feature.chat.logChatChipTapped
import com.untangle.feature.chat.logChatClosed
import com.untangle.feature.chat.logChatOpened
import com.untangle.feature.chat.logChatReportSubmitted
import com.untangle.feature.chat.logChatSplitMoreTapped
import com.untangle.feature.chat.logChatTurnSent
import com.untangle.feature.chat.logCreatedSubtaskCompleted
import com.untangle.feature.chat.logTaskCreated
import com.untangle.feature.chat.logTaskSplitSaved
import com.untangle.feature.chat.logVoiceInputCompleted
import com.untangle.feature.chat.logVoiceInputDiscarded
import com.untangle.feature.chat.logVoiceInputFailed
import com.untangle.feature.chat.logVoiceInputStarted
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.VoiceBarUiState
import com.untangle.feature.chat.presentation.contract.constants.SampleSplitIntro
import com.untangle.feature.chat.presentation.contract.constants.UNKNOWN_TURN_TEXT
import com.untangle.feature.chat.presentation.contract.constants.chipQuestionText
import com.untangle.feature.chat.presentation.contract.constants.dumpSavedText
import com.untangle.feature.chat.presentation.contract.constants.splitMoreText
import com.untangle.feature.chat.presentation.contract.constants.splitRequestText
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.ProposalStatus
import com.untangle.feature.chat.presentation.contract.state.ReportTargetUiState
import com.untangle.feature.chat.presentation.contract.state.TURN_RESULT_BASE
import com.untangle.feature.chat.presentation.contract.state.baselineTask
import com.untangle.feature.chat.presentation.contract.state.resultId
import com.untangle.feature.chat.presentation.contract.state.sessionId
import com.untangle.feature.chat.presentation.contract.state.toStored
import com.untangle.feature.chat.presentation.contract.state.toTask
import com.untangle.feature.chat.presentation.contract.state.toUiState
import com.untangle.feature.chat.presentation.contract.state.turnIndex
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

private const val KEY_LAST_REQUEST_ID = "chat.lastRequestId"
private const val KEY_OPEN_SOURCE = "chat.openSource"

/** 탱글 진행 상황 조회 간격 — 백엔드 문서의 앱 권장값(1초). */
private const val TANGLE_PROGRESS_INTERVAL_MILLIS = 1_000L

/** 질문 직접 입력 상한(탱글 계약 `answers[].text` 1~500자). */
private const val TANGLE_ANSWER_MAX_LENGTH = 500

/** 대화 엔드포인트 턴의 TTI trace — 이름은 임시(개요 U8 미결). */
private const val TTI_TURN = "chat:turn"

/** 전사를 한 번에 불러오는 행 수(대화 약 15번). 위쪽 끝에 닿으면 이만큼씩 늘린다. */
internal const val TRANSCRIPT_PAGE_SIZE = 30

/** 이 시간이 지나면 보내기를 누른 것으로 다룬다. */
internal const val VOICE_MAX_MILLIS = 60_000L

internal const val VOICE_TICK_MILLIS = 100L

/** 녹음 바 소리 크기 막대의 칸 수(Figma Bar/Voice). */
internal const val VOICE_LEVEL_SLOTS = 40

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class ChatViewModel @Inject constructor(
    private val chatRepository: ChatRepository,
    private val reportRepository: ReportRepository,
    private val analyticsHelper: AnalyticsHelper,
    private val tti: TtiTracker,
    private val savedStateHandle: SavedStateHandle,
    private val speechRecognizer: SpeechRecognizer,
    private val tangleRepository: TangleRepository,
) : BaseViewModel<ChatContract.State, ChatContract.Intent, ChatContract.Event, ChatContract.SideEffect>(
    ChatContract.State(voiceAvailable = speechRecognizer.isAvailable),
) {

    private var listenJob: Job? = null
    private var sendVoiceRequested = false

    private val windowLimit = MutableStateFlow<Int?>(null)

    /**
     * 할 일을 만드는 write는 한 번에 하나 — 저장 CTA에 디바운스가 없고 상태는 write가 **반환된
     * 뒤에야** 서므로 상태만으로는 더블탭을 막을 수 없다(같은 항목이 두 벌 쓰인다).
     */
    private var writeInFlight = false

    private class Visit(var cardsSaved: Int = 0)

    private var visit: Visit? = null

    /**
     * [request]는 처리 뒤에도 스택에 남으므로 `id`마다 한 번만 처리한다. 처리 기록은 턴이 대화에 쓰인 뒤에 남겨,
     * 그 전에 프로세스가 끝나면 복원 뒤 다시 처리한다.
     */
    fun onShown(request: ChatRequest?) {
        val fresh = request?.takeIf {
            it.id != savedStateHandle.get<String>(KEY_LAST_REQUEST_ID) && it.id != pendingRequestId
        }
        val reentered = visit == null
        if (reentered) {
            visit = Visit()
            // 직전 열림에서 결과를 못 보고 나간 턴을 회수하지 않으면 이번 열림의 턴 시간에 섞인다.
            tti.cancelAll()
            // 채팅 탭이 맨 위인 채 프로세스가 끝났다 복원되면 처리한 요청이라도 그 열림의 출처를 잇는다.
            val source = fresh?.source ?: savedStateHandle.get<String>(KEY_OPEN_SOURCE) ?: SOURCE_FAB
            savedStateHandle[KEY_OPEN_SOURCE] = source
            analyticsHelper.logChatOpened(source)
        }
        enterChat(reentered)
        fresh ?: return
        pendingRequestId = fresh.id
        when (fresh) {
            is ChatRequest.SplitTask -> onEnterSplitTarget(fresh.id, fresh.taskId)
            is ChatRequest.SplitIntro -> onEnterSplitIntro(fresh.id)
            is ChatRequest.Open -> savedStateHandle[KEY_LAST_REQUEST_ID] = fresh.id
            is ChatRequest.AttachTasks -> {
                savedStateHandle[KEY_LAST_REQUEST_ID] = fresh.id
                dispatch(ChatContract.Event.TaskChipsReplaced(fresh.taskIds))
            }
        }
    }

    /** 처리 중인 요청 — 처리 기록이 남기 전의 회전·재진입이 같은 턴을 또 얹지 않게 한다. */
    private var pendingRequestId: String? = null

    fun onHidden() {
        val closed = visit ?: return
        visit = null
        savedStateHandle.remove<String>(KEY_OPEN_SOURCE)
        analyticsHelper.logChatClosed(cardsSaved = closed.cardsSaved)
    }

    /**
     * 진입 준비 — 포인터가 서고 그 대화의 첫 창이 State에 착지할 때까지다.
     */
    private var entryRestoreJob: Job? = null

    init {
        viewModelScope.launch {
            windowLimit.filterNotNull()
                .flatMapLatest { limit ->
                    chatRepository.observeConversation(limit).map { limit to it }
                }
                .collect { (limit, window) ->
                    // 구독이 바뀌기 전에 이미 방출된 옛 창은 버린다.
                    if (limit != windowLimit.value) return@collect
                    if (window != null) {
                        dispatch(ChatContract.Event.ConversationLoaded(window))
                    } else {
                        // wipe로 포인터가 사라졌다 — 옛 대화를 쥐면 다음 진입이 다시 열지 않는다.
                        windowLimit.value = null
                        dispatch(ChatContract.Event.ConversationCleared)
                    }
                }
        }

        uiState.map { state -> (state.taskChipIds + state.sessionHistory.history.userTaskIds()).distinct() }
            .distinctUntilChanged()
            .flatMapLatest { ids -> chatRepository.observeTaskTitles(ids).map { found -> ids.associateWith(found::get) } }
            .map(ChatContract.Event::TaskTitlesLoaded)
            .onEach(::dispatch)
            .launchIn(viewModelScope)
    }

    override fun handleIntent(intent: ChatContract.Intent) {
        when (intent) {
            is ChatContract.Intent.SendTurn ->
                onSendTurn(intent.text, taskIds = intent.taskIds, targetId = intent.targetId)

            is ChatContract.Intent.RemoveChip ->
                dispatch(ChatContract.Event.TaskChipsReplaced(currentState.taskChipIds - intent.taskId))

            is ChatContract.Intent.ThumbsUp -> onThumbsUp(intent.target)

            is ChatContract.Intent.ReportMessage ->
                dispatch(ChatContract.Event.ReportOpened(intent.target))

            is ChatContract.Intent.SubmitReport -> onSubmitReport(intent.typeIndex, intent.detailText)

            ChatContract.Intent.DismissReport ->
                dispatch(ChatContract.Event.ReportClosed)

            is ChatContract.Intent.TapChip -> onTapChip(intent.chip)

            is ChatContract.Intent.ToggleDumpItem ->
                currentState.findDumpCard(intent.cardId)?.let { card ->
                    rewrite(card.copy(checked = card.checked.toggle(intent.taskId)))
                }

            is ChatContract.Intent.SaveDumpCard -> onSaveDumpCard(intent.cardId)

            is ChatContract.Intent.SplitMore -> onSplitMore(intent.cardId)

            is ChatContract.Intent.EditSplitCard -> onEditSplitCard(intent)

            is ChatContract.Intent.SaveSplitCard -> onSaveSplitCard(intent.cardId)

            is ChatContract.Intent.OpenPlacement -> setSideEffect(
                intent.plannedFor?.let(ChatContract.SideEffect::NavigateToPlanDay) ?: ChatContract.SideEffect.NavigateToTodo,
            )

            is ChatContract.Intent.AcceptProposal -> onAcceptProposal(intent.cardId)

            is ChatContract.Intent.RejectProposal -> onRejectProposal(intent.cardId)

            is ChatContract.Intent.SelectQuestionOption ->
                answerQuestion(intent.cardId, intent.questionId, TangleAnswer(optionId = intent.optionId))

            is ChatContract.Intent.AnswerQuestionText -> intent.text.trim().take(TANGLE_ANSWER_MAX_LENGTH)
                .takeIf { it.isNotEmpty() }
                ?.let { answerQuestion(intent.cardId, intent.questionId, TangleAnswer(text = it)) }

            is ChatContract.Intent.SkipQuestion ->
                answerQuestion(intent.cardId, intent.questionId, TangleAnswer(text = TANGLE_SKIP_ANSWER))

            is ChatContract.Intent.ShowQuestion -> currentState.findQuestionCard(intent.cardId)
                ?.takeIf { intent.index in it.questions.indices && it.index != intent.index }
                ?.let { rewrite(it.copy(index = intent.index)) }

            is ChatContract.Intent.SubmitAnswers -> onSubmitAnswers(intent.cardId)

            ChatContract.Intent.LoadMore -> {
                val limit = windowLimit.value
                if (limit != null) {
                    windowLimit.value = limit + TRANSCRIPT_PAGE_SIZE
                }
            }

            ChatContract.Intent.RequestRestart ->
                dispatch(ChatContract.Event.RestartRequested(visible = true))

            ChatContract.Intent.DismissRestart ->
                dispatch(ChatContract.Event.RestartRequested(visible = false))

            ChatContract.Intent.ConfirmRestart -> onConfirmRestart()

            is ChatContract.Intent.TapMic ->
                if (intent.permissionGranted) startListening() else setSideEffect(ChatContract.SideEffect.RequestMicPermission)

            is ChatContract.Intent.MicPermissionResult ->
                if (intent.granted) startListening() else setSideEffect(ChatContract.SideEffect.ShowMicPermissionSnackbar)

            ChatContract.Intent.SendVoice -> onSendVoice()

            ChatContract.Intent.DiscardVoice -> if (currentState.voiceBar != null) {
                analyticsHelper.logVoiceInputDiscarded()
                cancelVoice()
            }

            ChatContract.Intent.CancelVoice -> cancelVoice()
        }
    }

    /**
     * 녹음 바는 보내기·휴지통·[cancelVoice]로만 닫힌다. 듣는 동안 모은 글을 [VoiceBarUiState.transcript]에
     * 보이고, 인식기가 먼저 끝나면(중간 실패 전에 모은 조각) 최종 글을 거기 두고 보내기를 기다린다. 실패는 바를 닫고 안내한다.
     */
    private fun startListening() {
        if (currentState.voiceBar != null) return
        analyticsHelper.logVoiceInputStarted()
        sendVoiceRequested = false
        dispatch(ChatContract.Event.VoiceBarChanged(VoiceBarUiState()))
        listenJob = viewModelScope.launch {
            var level = 0f
            val ticker = launch {
                var elapsedMillis = 0L
                while (true) {
                    delay(VOICE_TICK_MILLIS)
                    elapsedMillis += VOICE_TICK_MILLIS
                    val bar = currentState.voiceBar ?: break
                    dispatch(
                        ChatContract.Event.VoiceBarChanged(
                            bar.copy(
                                elapsedSeconds = (elapsedMillis / 1_000).toInt(),
                                levels = (bar.levels + level).takeLast(VOICE_LEVEL_SLOTS),
                            ),
                        ),
                    )
                    level = 0f
                    if (elapsedMillis >= VOICE_MAX_MILLIS) {
                        onSendVoice()
                        break
                    }
                }
            }
            val result = speechRecognizer.listen(
                onLevel = { level = maxOf(level, it) },
                onText = { text ->
                    currentState.voiceBar?.let { dispatch(ChatContract.Event.VoiceBarChanged(it.copy(transcript = text))) }
                },
            )
            ticker.cancel()
            val bar = currentState.voiceBar
            if (!sendVoiceRequested && result is VoiceResult.Text && bar != null) {
                dispatch(ChatContract.Event.VoiceBarChanged(bar.copy(transcript = result.text)))
            } else {
                finishVoice(result)
            }
        }
    }

    private fun onSendVoice() {
        val bar = currentState.voiceBar ?: return
        // 듣기가 끝난 뒤의 transcript만 최종 글이다 — 듣는 중의 글은 stop() 뒤 최종 결과로 보낸다.
        if (listenJob?.isActive != true && bar.transcript != null) {
            finishVoice(VoiceResult.Text(bar.transcript))
        } else {
            sendVoiceRequested = true
            speechRecognizer.stop()
        }
    }

    private fun finishVoice(result: VoiceResult) {
        listenJob = null
        dispatch(ChatContract.Event.VoiceBarChanged(null))
        when (result) {
            is VoiceResult.Text -> {
                analyticsHelper.logVoiceInputCompleted(textLength = result.text.length)
                onSendTurn(result.text)
            }
            is VoiceResult.Failed -> {
                analyticsHelper.logVoiceInputFailed(result.reason)
                setSideEffect(ChatContract.SideEffect.ShowMessage(result.reason.toUserMessage()))
            }
        }
    }

    private fun cancelVoice() {
        listenJob?.cancel()
        listenJob = null
        dispatch(ChatContract.Event.VoiceBarChanged(null))
    }

    override fun reduce(state: ChatContract.State, event: ChatContract.Event): ChatContract.State =
        when (event) {
            is ChatContract.Event.ConversationLoaded -> state.copy(sessionHistory = event.window.toUiState())

            ChatContract.Event.ConversationCleared ->
                ChatContract.State(voiceAvailable = state.voiceAvailable, voiceBar = state.voiceBar)

            is ChatContract.Event.EntryResolved -> state.copy(splitTargets = event.targets)

            is ChatContract.Event.TurnSent ->
                state.copy(
                    loading = true,
                    options = emptyList(),
                    progressLabel = null,
                    taskChipIds = if (event.clearsChips) emptyList() else state.taskChipIds,
                )

            // 칩을 비운 직후의 빈 조회가 방금 보낸 말풍선의 제목을 지우지 않게 합친다.
            is ChatContract.Event.TaskTitlesLoaded -> state.copy(taskTitles = state.taskTitles + event.titles)

            is ChatContract.Event.TurnReceived ->
                state.copy(
                    loading = false,
                    options = when (val turn = event.turn) {
                        is ChatTurn.Chat -> turn.options
                        is ChatTurn.Tasks -> turn.options
                        is ChatTurn.Unknown -> emptyList()
                    },
                )

            ChatContract.Event.TurnFailed -> state.copy(loading = false, progressLabel = null)

            ChatContract.Event.TangleTurnLanded -> state.copy(loading = false, options = emptyList(), progressLabel = null)

            is ChatContract.Event.ProgressChanged -> if (state.loading) state.copy(progressLabel = event.label) else state

            is ChatContract.Event.ThumbsUpToggled ->
                state.copy(thumbsUpIds = state.thumbsUpIds.toggle(event.id))

            is ChatContract.Event.ReportOpened -> state.copy(reportTarget = event.target)

            ChatContract.Event.ReportClosed -> state.copy(reportTarget = null)

            is ChatContract.Event.ReportSubmitted ->
                state.copy(reportedIds = state.reportedIds + event.id)

            is ChatContract.Event.RestartRequested -> state.copy(restartDialogVisible = event.visible)

            // 새 대화의 결과 버블 id(`turn#n`)는 옛 대화와 겹친다 — 피드백 표시를 비우지 않으면 유령 표시가 남는다.
            ChatContract.Event.RestartConfirmed ->
                state.copy(
                    restartDialogVisible = false,
                    options = emptyList(),
                    thumbsUpIds = emptySet(),
                    reportedIds = emptySet(),
                )

            is ChatContract.Event.VoiceBarChanged -> state.copy(voiceBar = event.bar)

            is ChatContract.Event.TaskChipsReplaced -> {
                // 관찰하지 않던 동안의 제목은 낡았을 수 있어, 다시 읽을 때까지 칩도 토큰도 되지 않게 버린다.
                val observed = (state.taskChipIds + state.sessionHistory.history.userTaskIds()).toSet()
                state.copy(taskChipIds = event.ids, taskTitles = state.taskTitles - (event.ids.toSet() - observed))
            }
        }

    /**
     * 이미 대화를 구독 중이면(VM이 살아 있는 재진입) 그대로 둔다. 쪼개기 후보는 매번 다시 읽는다 —
     * 프로세스 데스 복원 직후엔 State가 비어 있고, 다른 탭에 있는 동안 할 일이 바뀌었을 수 있다.
     * 도는 진입은 끊지 않는다 — 끊으면 그것을 기다리던 쪼개기가 창이 서기 전에 풀린다. 회전이면 그대로 두고,
     * 다른 탭에 다녀온 재진입이면 그것이 끝난 뒤 후보를 다시 읽는다.
     */
    private fun enterChat(reentered: Boolean) {
        val running = entryRestoreJob?.takeIf { it.isActive }
        if (running != null && !reentered) return
        entryRestoreJob = viewModelScope.launch {
            running?.join()
            if (windowLimit.value == null) open()
            resolveEntry()
        }
    }

    /**
     * 포인터를 세우고(없거나 그리지 않는 옛 행만 있으면 행 0개인 새 대화) 구독한 뒤, 그 대화의 창이 State에 착지해야
     * 돌아온다 — 발화는 창이 준 conversationId에만 쓸 수 있다.
     */
    private suspend fun open() {
        val conversationId = chatRepository.observeConversation(TRANSCRIPT_PAGE_SIZE).first()?.toUiState()
            ?.takeUnless { it.retiredOnly }?.conversationId
            ?: chatRepository.startConversation(emptyList())
        windowLimit.value = TRANSCRIPT_PAGE_SIZE
        uiState.first { it.sessionHistory.conversationId == conversationId }
    }

    private fun onConfirmRestart() {
        if (currentState.loading) return
        dispatch(ChatContract.Event.RestartConfirmed)
        viewModelScope.launch {
            chatRepository.startConversation(emptyList())
            // 더 불러온 창은 옛 대화의 것이다 — 새 대화는 첫 쪽부터.
            windowLimit.value = TRANSCRIPT_PAGE_SIZE
            resolveEntry()
        }
    }

    private fun onTapChip(chip: ChatChip) {
        if (!currentState.emptyConversation) return
        analyticsHelper.logChatChipTapped(chip)
        onSendTurn(chipQuestionText(chip))
    }

    /**
     * 수정 시트 [쪼개기] — 세션 유무는 [onSendTurn]이 처리한다. 진입 준비를 **기다린 뒤** 얹는다: 포인터와 첫
     * 창이 서기 전엔 발화를 쓸 대화가 없다.
     */
    private fun onEnterSplitTarget(requestId: String, itemId: String) {
        viewModelScope.launch {
            entryRestoreJob?.join()
            chatRepository.getSplitTargetTitle(itemId)?.let { onSendTurn(splitRequestText(it), targetId = itemId) }
            savedStateHandle[KEY_LAST_REQUEST_ID] = requestId
        }
    }

    private fun onEnterSplitIntro(requestId: String) {
        viewModelScope.launch {
            entryRestoreJob?.join()
            addSplitIntro()
            savedStateHandle[KEY_LAST_REQUEST_ID] = requestId
        }
    }

    private suspend fun addSplitIntro() {
        // 다시 열어도 안내가 쌓이지 않게, 꼬리에 이미 있으면 건너뛴다.
        if (currentState.loading || currentState.splitIntroAtTail) return
        val conversationId = currentState.sessionHistory.conversationId ?: return
        chatRepository.appendMessage(conversationId, SampleSplitIntro.toStored())
    }

    /**
     * 체크한 것만 기기에 반영한다 — 이 카드의 항목은 서버 스냅샷에 이미 있으므로 `sent`는 비운다
     * (기준선이 비면 [ChatRepository.applyTurn]이 "대기 중 사용자가 지운 것"으로 오인하지 않는다).
     */
    private fun onSaveDumpCard(cardId: String) {
        val state = currentState
        val conversationId = state.sessionHistory.conversationId ?: return
        val card = state.findDumpCard(cardId) ?: return
        if (card.saved) return
        val opened = visit
        val picked = card.items.filter { it.id in card.checked }
        if (picked.isEmpty()) return
        val sessionId = card.sessionId ?: state.sessionHistory.serverSessionId ?: return
        launchWrite {
            val created = chatRepository.applyDump(sessionId, picked.map { it.toTask() })
            created.forEach { analyticsHelper.logTaskCreated(it, CardType.Dump) }
            updateStored(conversationId, card.copy(saved = true))
            if (opened != null && visit === opened) opened.cardsSaved += 1
            analyticsHelper.logChatCardSaved(
                cardType = CardType.Dump,
                offeredCount = card.items.size,
                savedCount = picked.size,
            )

            onSendTurn(dumpSavedText(picked.map { it.title }))
        }
    }

    private fun onSplitMore(cardId: String) {
        val state = currentState
        // 전송이 무시되는 동안 잠그면 새 카드 없이 초안만 잃는다.
        if (state.loading) return
        val card = state.findSplitCard(cardId) ?: return
        rewrite(card.copy(superseded = true))
        analyticsHelper.logChatSplitMoreTapped(taskId = card.parent.id)
        onSendTurn(splitMoreText(card.parent.title), targetId = card.parent.id)
    }

    /** 카드가 진실 공급원이다 — 시트가 고친 초안을 그대로 반영한다. */
    private fun onSaveSplitCard(cardId: String) {
        val state = currentState
        val conversationId = state.sessionHistory.conversationId ?: return
        val card = state.findSplitCard(cardId) ?: return
        if (card.saved || card.superseded) return
        val opened = visit
        val sessionId = card.sessionId ?: state.sessionHistory.serverSessionId ?: return
        launchWrite {
            val parent = card.parent
            val created = chatRepository.applySplit(sessionId, card.baselineTask(), card.toTask())
            created.forEach { analyticsHelper.logTaskCreated(it, CardType.Split) }
            // 반영이 만든 행은 전부 active다 — 체크된 채 저장된 단계만 뒤이어 완료로 돌린다.
            val completedIds = chatRepository.markDone(card.subtasks.filter { it.isDone }.map { it.id }).toSet()
            created.filter { it.parentId != null && it.id in completedIds }
                .forEach { analyticsHelper.logCreatedSubtaskCompleted(it) }
            updateStored(conversationId, card.copy(saved = true))
            if (opened != null && visit === opened) opened.cardsSaved += 1
            analyticsHelper.logChatCardSaved(
                cardType = CardType.Split,
                offeredCount = card.subtasks.size,
                savedCount = card.subtasks.size,
            )
            analyticsHelper.logTaskSplitSaved(
                taskId = parent.id,
                subtaskCount = card.subtasks.size,
            )
            // 저장한 뒤 다시 읽은 자리를 알린다 — 그사이 지워진 부모는 놓인 자리가 없다.
            chatRepository.getPlacement(parent.id)?.let { placement ->
                val notice = MessageUiState.SaveNotice(
                    plannedFor = placement.plannedFor,
                    plannedTime = placement.plannedTime,
                    estimatedMinutes = placement.estimatedMinutes,
                )
                chatRepository.appendMessage(conversationId, notice.toStored())
            }

            onSendTurn(dumpSavedText(listOf(parent.title)))
        }
    }

    private fun onEditSplitCard(intent: ChatContract.Intent.EditSplitCard) {
        val state = currentState
        val conversationId = state.sessionHistory.conversationId ?: return
        val card = state.findSplitCard(intent.cardId) ?: return
        if (card.saved || card.superseded) return
        // 쓰기 판정은 부모·단계 전체 비교다 — CardField에는 날짜·시각이 없어 그 변경은 fields가 비어도 저장한다.
        if (card.parent == intent.parent && card.subtasks == intent.subtasks) return
        val fields = buildList {
            if (card.parent.title != intent.parent.title) add(CardField.Title)
            if (card.parent.estimatedMinutes != intent.parent.estimatedMinutes) add(CardField.Estimate)
            if (card.parent.remindAt != intent.parent.remindAt) add(CardField.Reminder)
            if (card.subtasks != intent.subtasks) add(CardField.Subtask)
            if (card.parent.description != intent.parent.description) add(CardField.Memo)
        }
        launchWrite {
            if (updateStored(conversationId, card.copy(parent = intent.parent, subtasks = intent.subtasks))) {
                fields.forEach { analyticsHelper.logChatCardEdited(CardType.Split, it) }
            }
        }
    }

    /** 저장 전 카드의 초안을 고쳐 쓴다 — 화면은 저장소가 다시 방출한 창으로 바뀐다. */
    private fun rewrite(card: MessageUiState) {
        val conversationId = currentState.sessionHistory.conversationId ?: return
        viewModelScope.launch { updateStored(conversationId, card) }
    }

    private suspend fun updateStored(conversationId: String, message: MessageUiState): Boolean {
        val stored = message.toStored()
        return chatRepository.updateMessage(conversationId, stored.messageId, stored.payload)
    }

    private suspend fun resolveEntry() {
        dispatch(ChatContract.Event.EntryResolved(chatRepository.splitTargetTasks().map { it.toUiState() }))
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

    private fun onThumbsUp(target: ReportTargetUiState) {
        val turningOn = target.turnId !in currentState.thumbsUpIds
        dispatch(ChatContract.Event.ThumbsUpToggled(target.turnId))
        if (turningOn) analyticsHelper.logChatAiThumbsUp(target.message.sessionId, target.message.turnIndex)
    }

    /**
     * `sessionId`는 **서버 AI 세션 id** — 다른 값이면 백엔드가 `404 ai session not found`라 클라이언트
     * 생성 uuid는 모든 신고를 실패시킨다(AI 턴 전이면 null, 서버 수용). 접수됐을 때만 완료 표시를
     * 남긴다 — 실패는 스낵바만이라 행이 남아 재시도할 수 있다.
     */
    private fun onSubmitReport(typeIndex: Int, detailText: String?) {
        val s = currentState
        val target = s.reportTarget ?: return
        val reportType = ReportType.entries.getOrElse(typeIndex) { ReportType.OTHER }
        val sessionText = target.message.reportText()
        val sessionId = target.message.sessionId?.takeIf { it.isNotBlank() }
        val turnIndex = target.message.turnIndex
        dispatch(ChatContract.Event.ReportClosed)
        viewModelScope.launch {
            val ok = reportRepository.submit(sessionId, sessionText, reportType, detailText.orEmpty())
            if (ok) {
                dispatch(ChatContract.Event.ReportSubmitted(target.turnId))
                analyticsHelper.logChatReportSubmitted(sessionId, turnIndex, reportType)
            }
            setSideEffect(
                ChatContract.SideEffect.ReportDone(
                    if (ok) uiText(R.string.chat_report_submit_success)
                    else uiText(R.string.chat_report_submit_failure),
                ),
            )
        }
    }

    /**
     * 턴의 쓰기는 전부 보낸 순간의 대화에 간다 — 답이 늦게 와 그사이 대화가 바뀌어도 새 대화에 섞이지
     * 않고, 새 대화의 화면 상태도 건드리지 않는다. 새 탱글(`/api/v2/tangle/chat`)로 보낸다: 세션 id는 앱이 만들고,
     * 칩·쪼갤 대상은 `selected_targets`로 싣는다.
     */
    private fun onSendTurn(
        text: String,
        taskIds: List<String> = emptyList(),
        targetId: String? = null,
    ) {
        val state = currentState
        // 넘겨받은 뒤 지운 할 일은 제목을 잃어 칩에서 빠졌으므로 토큰으로도 싣지 않는다.
        val chipped = taskIds.filter { state.taskTitles[it] != null }
        if ((text.isBlank() && chipped.isEmpty()) || state.loading) return
        val conversationId = state.sessionHistory.conversationId ?: return
        // 이 턴의 번호(1부터) — 결과 버블·카드 id와 `turn_index`가 함께 쓴다. 새 대화는 0부터 다시 센다.
        val turnSeq = state.sessionHistory.turnSeq + 1
        // 녹음 바는 입력바만 가려 선택지·칩은 듣는 중에도 눌린다. 답을 기다리는 동안 음성 전송은 무시되므로 듣기를 먼저 버린다.
        if (state.voiceBar != null) cancelVoice()
        dispatch(ChatContract.Event.TurnSent(clearsChips = taskIds.isNotEmpty()))
        viewModelScope.launch {
            // 탱글이 모르는 항목(샘플·지운 할 일)을 가리키면 요청 전체가 거절된다 — 토큰째 뺀다.
            val targets = tangleRepository.selectedTargets(chipped + listOfNotNull(targetId))
            val known = targets.map { it.id }.toSet()
            val referenced = chipped.filter { it in known }
            val message = taskTokenMessage(referenced, text)
            if (message.isBlank()) {
                if (currentState.sessionHistory.conversationId == conversationId) dispatch(ChatContract.Event.TurnFailed)
                return@launch
            }
            analyticsHelper.logChatTurnSent(
                turnIndex = turnSeq,
                textLength = text.length,
                taskChipCount = referenced.size,
            )
            tti.start(TTI_TURN)
            chatRepository.appendMessage(conversationId, MessageUiState.User(message).toStored())
            chatRepository.setTurnSeq(conversationId, turnSeq)
            // 답하지 않은 질문 묶음은 새 메시지로 넘어간 것이다 — 뒤늦게 답을 보내면 탱글이 다른 묶음으로 거절한다.
            currentState.sessionHistory.history.filterIsInstance<MessageUiState.QuestionCard>()
                .filter { it.answerable }
                .forEach { updateStored(conversationId, it.copy(closed = true)) }
            runTangleTurn(conversationId, turnSeq, TangleInput.Text(message), targets)
        }
    }

    /** 질문 묶음의 답을 한 번에 보낸다 — 새 턴이다. 사용자 말풍선에는 고른 답을 줄마다 남긴다. */
    private fun onSubmitAnswers(cardId: String) {
        val state = currentState
        if (state.loading) return
        val conversationId = state.sessionHistory.conversationId ?: return
        val card = state.findQuestionCard(cardId)?.takeIf { it.answerable && it.complete } ?: return
        val turnSeq = state.sessionHistory.turnSeq + 1
        if (state.voiceBar != null) cancelVoice()
        dispatch(ChatContract.Event.TurnSent(clearsChips = false))
        viewModelScope.launch {
            updateStored(conversationId, card.copy(submitted = true))
            val summary = card.questions.joinToString("\n") { question ->
                val answer = card.answers.getValue(question.questionId)
                answer.optionId?.let { id -> question.options.orEmpty().firstOrNull { it.optionId == id }?.text }
                    ?: answer.text.orEmpty()
            }
            tti.start(TTI_TURN)
            chatRepository.appendMessage(conversationId, MessageUiState.User(summary).toStored())
            chatRepository.setTurnSeq(conversationId, turnSeq)
            runTangleTurn(conversationId, turnSeq, TangleInput.Answers(card.answers), emptyList())
        }
    }

    private suspend fun runTangleTurn(
        conversationId: String,
        turnSeq: Int,
        input: TangleInput,
        targets: List<TangleTarget>,
    ) {
        // 답보다 먼저 남긴다 — 답이 착지한 직후의 다음 전송이 같은 대화에 다른 세션을 또 만들지 않게.
        // 옛 대화의 세션 id가 UUID 표준 표기가 아니면 백엔드가 422로 거절하므로 새로 만든다.
        val sessionId = currentState.sessionHistory.serverSessionId
            ?.takeIf { currentState.sessionHistory.conversationId == conversationId && it.isCanonicalUuid() }
            ?: UUID.randomUUID().toString().also { chatRepository.setServerSession(conversationId, it) }
        val turnId = UUID.randomUUID().toString()
        val poller = viewModelScope.launch {
            var lastStep = -1
            while (true) {
                delay(TANGLE_PROGRESS_INTERVAL_MILLIS)
                val progress = tangleRepository.progress(sessionId, turnId) ?: continue
                // 늦게 도착한 조회(직전보다 작은 step)는 버린다.
                val step = progress.step ?: lastStep
                if (step < lastStep) continue
                lastStep = step
                if (currentState.sessionHistory.conversationId == conversationId) {
                    progress.label?.let { dispatch(ChatContract.Event.ProgressChanged(it)) }
                }
            }
        }
        val outcome = try {
            tangleRepository.chat(sessionId, turnId, input, targets)
        } finally {
            poller.cancel()
        }
        when (outcome) {
            is ChatOutcome.Success -> {
                writeTangleAnswer(conversationId, turnSeq, sessionId, outcome.value)
                if (currentState.sessionHistory.conversationId == conversationId) {
                    dispatch(ChatContract.Event.TangleTurnLanded)
                }
                tti.end(TTI_TURN, TtiOutcome.SUCCESS)
            }
            is ChatOutcome.Failure -> failTurn(conversationId, outcome, sessionExpired = outcome.sessionRejected)
        }
    }

    /** 답변 → 브리핑 → 제안 안내 → 제안 카드 → 질문 묶음 순서로 쓴다. 그릴 것이 하나도 없으면 업데이트 안내를 남긴다. */
    private suspend fun writeTangleAnswer(conversationId: String, turnSeq: Int, sessionId: String, turn: TangleTurn) {
        val rows = buildList {
            turn.answerText?.let {
                add(MessageUiState.Ai(id = resultId(TURN_RESULT_BASE, turnSeq), text = it, sessionId = sessionId, turnIndex = turnSeq))
            }
            turn.briefing?.let { add(MessageUiState.BriefingCard(id = "briefing#$turnSeq", briefing = it)) }
            turn.askText?.let {
                add(MessageUiState.Ai(id = resultId(TANGLE_ASK_BASE, turnSeq), text = it, sessionId = sessionId, turnIndex = turnSeq))
            }
            turn.proposals.forEach { proposal ->
                add(
                    MessageUiState.ProposalCard(
                        id = "proposal#${proposal.proposalId}",
                        proposal = proposal,
                        sessionId = sessionId,
                        turnIndex = turnSeq,
                    ),
                )
            }
            if (turn.questions.isNotEmpty()) {
                add(
                    MessageUiState.QuestionCard(
                        id = "questions#${turn.responseId}",
                        questions = turn.questions,
                        sessionId = sessionId,
                        turnIndex = turnSeq,
                    ),
                )
            }
        }.ifEmpty {
            listOf(MessageUiState.Ai(id = resultId(TURN_RESULT_BASE, turnSeq), text = UNKNOWN_TURN_TEXT, sessionId = sessionId, turnIndex = turnSeq))
        }
        rows.forEach { chatRepository.appendMessage(conversationId, it.toStored()) }
    }

    /** 수락 — 연산을 기기에 적용하고 결과를 보관한 뒤, 동기화는 기다리지 않고 뒤에서 보낸다. */
    private fun onAcceptProposal(cardId: String) {
        val conversationId = currentState.sessionHistory.conversationId ?: return
        val card = currentState.findProposalCard(cardId) ?: return
        if (card.status == ProposalStatus.ACCEPTED || card.status == ProposalStatus.REJECTED) return
        val opened = visit
        launchWrite {
            updateStored(conversationId, card.copy(status = ProposalStatus.APPLYING))
            when (val result = tangleRepository.accept(card.sessionId, card.proposal)) {
                is TangleApplyResult.Applied -> {
                    val placedFor = if (result.deleted) null else chatRepository.getPlacement(result.itemId)?.plannedFor
                    updateStored(conversationId, card.copy(status = ProposalStatus.ACCEPTED, placedFor = placedFor))
                    if (opened != null && visit === opened) opened.cardsSaved += 1
                }
                is TangleApplyResult.Failed -> {
                    updateStored(conversationId, card.copy(status = ProposalStatus.FAILED))
                    setSideEffect(ChatContract.SideEffect.ShowMessage(uiText(R.string.chat_tangle_apply_failed)))
                }
            }
            viewModelScope.launch { tangleRepository.sync() }
        }
    }

    private fun onRejectProposal(cardId: String) {
        val conversationId = currentState.sessionHistory.conversationId ?: return
        val card = currentState.findProposalCard(cardId) ?: return
        if (card.status != ProposalStatus.PENDING) return
        launchWrite {
            updateStored(conversationId, card.copy(status = ProposalStatus.REJECTED))
            tangleRepository.reject(card.proposal.proposalId)
            viewModelScope.launch { tangleRepository.sync() }
        }
    }

    /** 답을 남기고, 아직 답하지 않은 다음 질문으로 넘어간다(없으면 그 자리). */
    private fun answerQuestion(cardId: String, questionId: String, answer: TangleAnswer) {
        val card = currentState.findQuestionCard(cardId)?.takeIf { it.answerable } ?: return
        val answers = card.answers + (questionId to answer)
        val current = card.questions.indexOfFirst { it.questionId == questionId }.takeIf { it >= 0 } ?: return
        val next = (card.questions.indices.drop(current + 1) + card.questions.indices.take(current))
            .firstOrNull { card.questions[it].questionId !in answers }
            ?: current
        rewrite(card.copy(answers = answers, index = next))
    }

    private suspend fun failTurn(
        conversationId: String,
        failure: ChatOutcome.Failure,
        sessionExpired: Boolean,
    ) {
        // 발화는 그 대화에 남는다 — 다음 전송이 새 서버 세션을 열어 같은 대화에 잇는다.
        if (sessionExpired) chatRepository.setServerSession(conversationId, null)
        if (currentState.sessionHistory.conversationId == conversationId) {
            dispatch(ChatContract.Event.TurnFailed)
            setSideEffect(ChatContract.SideEffect.ShowMessage(failure.toUserMessage()))
        }
        analyticsHelper.logChatAiFailed(failure = failure)
        tti.end(TTI_TURN, TtiOutcome.FAILURE)
    }

    private fun ChatOutcome.Failure.toUserMessage(): UiText = when (status) {
        null -> uiText(if (tangleErrorCode != null) R.string.chat_error_unknown else R.string.chat_error_offline)
        // 다른 사용자의 탱글 세션 — 세션을 비웠으므로 다음 전송이 새 세션으로 이어진다.
        HttpResponseStatus.Forbidden.takeIf { sessionRejected } -> uiText(R.string.chat_error_session_expired)
        HttpResponseStatus.TooManyRequests -> uiText(
            if (quotaExceeded) R.string.chat_error_quota_exceeded else R.string.chat_error_rate_limited,
        )
        HttpResponseStatus.InternalServerError,
        HttpResponseStatus.NotImplemented,
        HttpResponseStatus.BadGateway,
        HttpResponseStatus.ServiceUnavailable,
        HttpResponseStatus.GatewayTimeout,
        -> uiText(R.string.chat_error_server_busy)
        HttpResponseStatus.BadRequest, HttpResponseStatus.UnprocessableEntity -> oversizedTaskTitle
            ?.let { uiText(R.string.chat_error_too_many_subtasks, it) }
            ?: uiText(R.string.chat_error_bad_request)
        HttpResponseStatus.NotFound -> uiText(R.string.chat_error_session_expired)
        HttpResponseStatus.Unauthorized, HttpResponseStatus.Forbidden -> uiText(R.string.chat_error_unauthorized)
        else -> uiText(R.string.chat_error_unknown)
    }

    private fun VoiceFailure.toUserMessage(): UiText = uiText(
        when (this) {
            VoiceFailure.NoSpeech -> R.string.chat_voice_error_no_speech
            VoiceFailure.Network -> R.string.chat_voice_error_network
            VoiceFailure.Busy -> R.string.chat_voice_error_busy
            VoiceFailure.Other -> R.string.chat_voice_error_other
        },
    )

    private fun Set<String>.toggle(id: String): Set<String> =
        if (id in this) this - id else this + id
}

/**
 * 히스토리 뒤에 붙는 **live 마커** — 저장하지 않는다. 순수 함수(같은 state → 같은 리스트)라
 * 렌더마다 재계산해도 안전하고, 새 턴을 세우는 reduce 분기가 마커를 따로 지울 필요가 없다.
 */
internal fun activeSegment(state: ChatContract.State): List<MessageUiState> = buildList {
    if (state.loading) add(MessageUiState.Typing)
}

private fun ChatContract.State.findDumpCard(id: String): MessageUiState.DumpCard? =
    sessionHistory.history.filterIsInstance<MessageUiState.DumpCard>().find { it.id == id }

private fun ChatContract.State.findSplitCard(id: String): MessageUiState.SplitCard? =
    sessionHistory.history.filterIsInstance<MessageUiState.SplitCard>().find { it.id == id }

private fun ChatContract.State.findProposalCard(id: String): MessageUiState.ProposalCard? =
    sessionHistory.history.filterIsInstance<MessageUiState.ProposalCard>().find { it.id == id }

private fun ChatContract.State.findQuestionCard(id: String): MessageUiState.QuestionCard? =
    sessionHistory.history.filterIsInstance<MessageUiState.QuestionCard>().find { it.id == id }

private fun String.isCanonicalUuid(): Boolean =
    length == 36 && runCatching { UUID.fromString(this).toString() == lowercase() }.getOrDefault(false)

/** 제안 안내 말풍선의 턴 스코프 id 기준 — 결과 버블(`turn#n`)과 겹치지 않는다. */
private const val TANGLE_ASK_BASE = "ask"

private fun MessageUiState.reportText(): String? = when (this) {
    is MessageUiState.DumpCard -> items.joinToString("\n") { "- ${it.title}" }
    is MessageUiState.SplitCard -> (listOf(parent.title) + subtasks.map { "- ${it.title}" }).joinToString("\n")
    is MessageUiState.Ai -> text
    is MessageUiState.ProposalCard -> listOfNotNull(
        proposal.proposalType,
        (proposal.content?.after ?: proposal.content?.before)?.title,
    ).joinToString("\n")
    else -> null
}

private fun List<MessageUiState>.userTaskIds(): List<String> =
    filterIsInstance<MessageUiState.User>().flatMap { user ->
        taskTokenSegments(user.text).filterIsInstance<MessageSegment.TaskRef>().map { it.taskId }
    }
