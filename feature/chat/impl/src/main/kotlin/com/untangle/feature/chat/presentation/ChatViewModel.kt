package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiOutcome
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.core.stt.VoiceFailure
import com.untangle.core.stt.SpeechRecognizer
import com.untangle.core.stt.VoiceResult
import com.untangle.feature.chat.ChatChip
import com.untangle.feature.chat.R
import com.untangle.feature.chat.SOURCE_FAB
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.chat.domain.model.ChatResponse
import com.untangle.feature.chat.domain.model.EventApplyException
import com.untangle.feature.chat.domain.model.EventApplyResult
import com.untangle.feature.chat.domain.model.ProposalApplication
import com.untangle.feature.chat.domain.model.ProposalChange
import com.untangle.feature.chat.domain.model.ProposalResult
import com.untangle.feature.chat.domain.model.QuestionAnswer
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.model.TaskProposal
import com.untangle.feature.chat.domain.model.taskTokenMessage
import com.untangle.feature.chat.domain.repository.CalendarEventRepository
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import com.untangle.feature.chat.domain.usecase.ApplyEventProposalUseCase
import com.untangle.feature.chat.logChatAiFailed
import com.untangle.feature.chat.logChatAiThumbsUp
import com.untangle.feature.chat.logChatChipTapped
import com.untangle.feature.chat.logChatClosed
import com.untangle.feature.chat.logChatOpened
import com.untangle.feature.chat.logChatReportSubmitted
import com.untangle.feature.chat.logChatTurnReceived
import com.untangle.feature.chat.logChatTurnSent
import com.untangle.feature.chat.logQuestionBundleClosed
import com.untangle.feature.chat.logQuestionBundleSent
import com.untangle.feature.chat.logQuestionBundleShown
import com.untangle.feature.chat.logCreatedSubtaskCompleted
import com.untangle.feature.chat.logTaskCreated
import com.untangle.feature.chat.logVoiceInputCompleted
import com.untangle.feature.chat.logVoiceInputDiscarded
import com.untangle.feature.chat.logVoiceInputFailed
import com.untangle.feature.chat.logVoiceInputStarted
import com.untangle.feature.chat.logWidgetOpened
import com.untangle.feature.chat.presentation.contract.BundleAnswer
import com.untangle.feature.chat.presentation.contract.BundlePanel
import com.untangle.feature.chat.presentation.contract.BundleProgressUiState
import com.untangle.feature.chat.presentation.contract.activeBundle
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.EventConfirmUiState
import com.untangle.feature.chat.presentation.contract.VoiceBarUiState
import com.untangle.feature.chat.presentation.contract.answerText
import com.untangle.feature.chat.presentation.contract.constants.PRESET_CHIP_QUESTION
import com.untangle.feature.chat.presentation.contract.constants.PRESET_SPLIT_REQUEST
import com.untangle.feature.chat.presentation.contract.constants.UNKNOWN_TURN_TEXT
import com.untangle.feature.chat.presentation.contract.constants.chipQuestionText
import com.untangle.feature.chat.presentation.contract.constants.splitRequestText
import com.untangle.feature.chat.presentation.contract.state.EventCardFailure
import com.untangle.feature.chat.presentation.contract.state.EventCardStatus
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.ProposalDecision
import com.untangle.feature.chat.presentation.contract.state.QuestionOptionUiState
import com.untangle.feature.chat.presentation.contract.state.QuestionUiState
import com.untangle.feature.chat.presentation.contract.state.ReportTargetUiState
import com.untangle.feature.chat.presentation.contract.state.TURN_RESULT_BASE
import com.untangle.feature.chat.presentation.contract.state.resultId
import com.untangle.feature.chat.presentation.contract.state.sessionId
import com.untangle.feature.chat.presentation.contract.state.toCard
import com.untangle.feature.chat.presentation.contract.state.toProposal
import com.untangle.feature.chat.presentation.contract.state.toStored
import com.untangle.feature.chat.presentation.contract.state.toUiState
import com.untangle.feature.chat.presentation.contract.state.turnIndex
import com.untangle.feature.chat.presentation.util.MessageSegment
import com.untangle.feature.chat.presentation.util.taskTokenSegments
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
import java.time.Clock
import javax.inject.Inject

private const val KEY_LAST_REQUEST_ID = "chat.lastRequestId"
private const val KEY_OPEN_SOURCE = "chat.openSource"

/** 대화 엔드포인트 턴의 TTI trace — 이름은 임시(개요 U8 미결). */
private const val TTI_TURN = "chat:turn"

/** 전사를 한 번에 불러오는 행 수(대화 약 15번). 위쪽 끝에 닿으면 이만큼씩 늘린다. */
internal const val TRANSCRIPT_PAGE_SIZE = 30

/** 이 시간이 지나면 보내기를 누른 것으로 다룬다. */
internal const val VOICE_MAX_MILLIS = 60_000L

internal const val VOICE_TICK_MILLIS = 100L

/** 녹음 바 소리 크기 막대의 칸 수(Figma Bar/Voice). */
internal const val VOICE_LEVEL_SLOTS = 40

internal const val BUNDLE_ADVANCE_DELAY_MILLIS = 300L

/** 서버가 묶음의 선택지를 만료하는 시간 — 그 뒤 제출은 422다. */
internal const val BUNDLE_EXPIRY_MILLIS = 24 * 60 * 60 * 1000L

private val BUNDLE_CLOSING_STATUSES = setOf(HttpResponseStatus.Conflict, HttpResponseStatus.UnprocessableEntity)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class ChatViewModel @Inject constructor(
    private val chatRepository: ChatRepository,
    private val reportRepository: ReportRepository,
    private val analyticsHelper: AnalyticsHelper,
    private val tti: TtiTracker,
    private val savedStateHandle: SavedStateHandle,
    private val speechRecognizer: SpeechRecognizer,
    private val calendarEventRepository: CalendarEventRepository,
    private val applyEventProposal: ApplyEventProposalUseCase,
) : BaseViewModel<ChatContract.State, ChatContract.Intent, ChatContract.Event, ChatContract.SideEffect>(
    ChatContract.State(voiceAvailable = speechRecognizer.isAvailable),
) {

    private val clock = Clock.systemUTC()

    private var listenJob: Job? = null
    private var sendVoiceRequested = false
    private var bundleAdvanceJob: Job? = null

    private val windowLimit = MutableStateFlow<Int?>(null)

    /**
     * 할 일을 만드는 write는 한 번에 하나 — 저장 CTA에 디바운스가 없고 상태는 write가 **반환된
     * 뒤에야** 서므로 상태만으로는 더블탭을 막을 수 없다(같은 항목이 두 벌 쓰인다).
     */
    private var writeInFlight = false

    private var visiting = false

    /**
     * [request]는 처리 뒤에도 스택에 남으므로 `id`마다 한 번만 처리한다. 처리 기록은 턴이 대화에 쓰인 뒤에 남겨,
     * 그 전에 프로세스가 끝나면 복원 뒤 다시 처리한다.
     */
    fun onShown(request: ChatRequest?) {
        val fresh = request?.takeIf {
            it.id != savedStateHandle.get<String>(KEY_LAST_REQUEST_ID) && it.id != pendingRequestId
        }
        val reentered = !visiting
        if (reentered) {
            visiting = true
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
            is ChatRequest.Open -> savedStateHandle[KEY_LAST_REQUEST_ID] = fresh.id
            is ChatRequest.AttachTasks -> {
                savedStateHandle[KEY_LAST_REQUEST_ID] = fresh.id
                dispatch(ChatContract.Event.TaskChipsReplaced(fresh.taskIds))
            }
            // 처리 기록을 먼저 남긴다 — 복원 뒤 다시 처리하면 사용자가 말하지 않은 순간에 마이크가 켜진다.
            is ChatRequest.StartMic -> {
                savedStateHandle[KEY_LAST_REQUEST_ID] = fresh.id
                fresh.widgetKind?.let(analyticsHelper::logWidgetOpened)
                requestVoice(fresh.id)
            }
        }
    }

    // 탭을 떠나면 취소한다 — 남으면 다음 진입 때 누르지 않은 마이크를 켠다.
    private var voiceRequestJob: Job? = null

    private fun requestVoice(requestId: String) {
        val entry = entryRestoreJob
        voiceRequestJob?.cancel()
        voiceRequestJob = viewModelScope.launch {
            entry?.join()
            // 칩 제목을 읽기 전엔 칩이 없어 보여 막는 상태를 놓친다.
            uiState.first { state -> state.taskChipIds.all { it in state.taskTitles } }
            dispatch(ChatContract.Event.VoiceRequested(requestId))
        }
    }

    // 마이크 버튼이 보이고 눌리는 조건과 같아야 한다(ChatInputStrip).
    private fun ChatContract.State.micReachable(): Boolean =
        voiceAvailable && voiceBar == null && !loading && !bundlePanelVisible && inputChipIds.isEmpty()

    private fun onTapMic(permissionGranted: Boolean) {
        if (permissionGranted) startListening() else setSideEffect(ChatContract.SideEffect.RequestMicPermission)
    }

    /** 처리 중인 요청 — 처리 기록이 남기 전의 회전·재진입이 같은 턴을 또 얹지 않게 한다. */
    private var pendingRequestId: String? = null

    fun onHidden() {
        if (!visiting) return
        visiting = false
        voiceRequestJob?.cancel()
        dispatch(ChatContract.Event.VoiceRequested(null))
        savedStateHandle.remove<String>(KEY_OPEN_SOURCE)
        analyticsHelper.logChatClosed()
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
                        val bundleBefore = currentState.bundleProgress?.key
                        val expired = window.toUiState().history.activeBundle()?.isExpired() == true
                        dispatch(ChatContract.Event.ConversationLoaded(window, bundleExpired = expired))
                        val bundle = currentState.activeBundle
                        if (bundle != null && !currentState.bundleReadOnly && currentState.bundleProgress?.key != bundleBefore) {
                            analyticsHelper.logQuestionBundleShown(questionCount = bundle.questions.size)
                        }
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
            is ChatContract.Intent.SendTurn -> onSendTurn(
                intent.text,
                taskIds = intent.taskIds,
                preset = intent.preset,
                arguments = intent.arguments,
            )

            is ChatContract.Intent.RemoveChip ->
                dispatch(ChatContract.Event.TaskChipsReplaced(currentState.taskChipIds - intent.taskId))

            is ChatContract.Intent.ThumbsUp -> onThumbsUp(intent.target)

            is ChatContract.Intent.ReportMessage ->
                dispatch(ChatContract.Event.ReportOpened(intent.target))

            is ChatContract.Intent.SubmitReport -> onSubmitReport(intent.typeIndex, intent.detailText)

            ChatContract.Intent.DismissReport ->
                dispatch(ChatContract.Event.ReportClosed)

            is ChatContract.Intent.TapChip -> onTapChip(intent.chip)

            is ChatContract.Intent.DecideProposal -> onDecideProposal(intent.cardId, intent.accept)

            is ChatContract.Intent.UndoProposal -> onUndoProposal(intent.cardId)
            is ChatContract.Intent.ReopenProposal -> onReopenProposal(intent.cardId)
            is ChatContract.Intent.EditProposal -> onEditProposal(intent)

            is ChatContract.Intent.DecideEventProposal -> onDecideEventProposal(intent.cardId, intent.apply)
            ChatContract.Intent.ConfirmEventProposal -> onConfirmEventProposal()
            ChatContract.Intent.DismissEventConfirm -> dispatch(ChatContract.Event.EventConfirmChanged(null))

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

            is ChatContract.Intent.TapMic -> onTapMic(intent.permissionGranted)

            // 막는 상태면 권한도 묻지 않고 버린다 — 듣지도 않을 마이크 권한을 묻게 된다.
            is ChatContract.Intent.TakeVoiceRequest -> if (intent.requestId == currentState.voiceRequestId) {
                dispatch(ChatContract.Event.VoiceRequested(null))
                if (intent.draftEmpty && currentState.micReachable()) onTapMic(intent.permissionGranted)
            }

            is ChatContract.Intent.MicPermissionResult ->
                if (intent.granted) startListening() else setSideEffect(ChatContract.SideEffect.ShowMicPermissionSnackbar)

            ChatContract.Intent.SendVoice -> onSendVoice()

            ChatContract.Intent.DiscardVoice -> if (currentState.voiceBar != null) {
                analyticsHelper.logVoiceInputDiscarded()
                cancelVoice()
            }

            ChatContract.Intent.CancelVoice -> cancelVoice()

            is ChatContract.Intent.AnswerBundleQuestion -> onAnswerBundleQuestion(intent.answer)

            is ChatContract.Intent.ShowBundleQuestion -> {
                val last = currentState.activeBundle?.questions?.lastIndex ?: return
                bundleAdvanceJob?.cancel()
                updateBundle { it.copy(index = intent.index.coerceIn(0, last)) }
            }

            is ChatContract.Intent.ChangeBundlePanel -> onChangeBundlePanel(intent.panel)

            ChatContract.Intent.SubmitBundle -> onSubmitBundle()
        }
    }

    private fun MessageUiState.Ai.isExpired(): Boolean =
        receivedAt?.let { clock.millis() - it >= BUNDLE_EXPIRY_MILLIS } == true

    /**
     * 만료는 저장하지 않고 이 시계로 그때그때 가린다 — 기기 시계가 잘못 앞서 있었어도 되돌리면 다시 답할 수 있다.
     * 창 방출만으로는 부족하다: VM은 Activity 스코프라 기록이 그대로면 24시간이 지나도 창이 다시 오지 않는다.
     */
    private fun refreshBundleExpiry() {
        dispatch(ChatContract.Event.BundleExpiryChecked(currentState.activeBundle?.isExpired() == true))
    }

    private fun onAnswerBundleQuestion(answer: BundleAnswer) {
        if (currentState.bundleReadOnly) return
        val progress = currentState.bundleProgress ?: return
        val last = currentState.activeBundle?.questions?.lastIndex ?: return
        val index = progress.index
        // 넘김은 마지막으로 정한 답만 따른다 — 고른 직후 직접 작성으로 바꾸면 적는 도중에 넘어가지 않는다.
        bundleAdvanceJob?.cancel()
        updateBundle { it.copy(answers = it.answers + (index to answer)) }
        if (index == last) return
        when (answer) {
            // 고른 체크가 잠깐 보인 뒤 넘어간다 — 그사이 사용자가 직접 옮겼으면 그 자리를 존중한다.
            is BundleAnswer.Option -> bundleAdvanceJob = viewModelScope.launch {
                delay(BUNDLE_ADVANCE_DELAY_MILLIS)
                updateBundle { if (it.key == progress.key && it.index == index) it.copy(index = index + 1) else it }
            }
            BundleAnswer.Skipped -> updateBundle { it.copy(index = index + 1) }
            is BundleAnswer.Written -> Unit
        }
    }

    private fun onChangeBundlePanel(panel: BundlePanel) {
        val progress = currentState.bundleProgress ?: return
        if (progress.panel == panel) return
        // 녹음 바가 입력바 슬롯을 쥔 동안 패널이 열리면 둘이 같은 자리를 두고 겹친다.
        if (panel != BundlePanel.CLOSED && currentState.voiceBar != null) return
        if (panel == BundlePanel.CLOSED) analyticsHelper.logQuestionBundleClosed()
        updateBundle { it.copy(panel = panel) }
    }

    private fun updateBundle(transform: (BundleProgressUiState) -> BundleProgressUiState) {
        val progress = currentState.bundleProgress ?: return
        dispatch(ChatContract.Event.BundleProgressChanged(transform(progress)))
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

    /**
     * 읽기 전용 묶음은 닫힌 채 시작한다 — 입력바를 가리지 않고 다시 보기로만 연다. 409의 두 쓰기가 한 창으로
     * 합쳐 오면 키가 그대로라 진행 상태가 남으므로, 읽기 전용으로 바뀐 순간에도 새로 시작한다.
     */
    private fun ChatContract.State.withBundleProgress(next: ChatContract.State): ChatContract.State {
        val key = next.sessionHistory.conversationId?.let { id -> next.activeBundle?.let { id to it.id } }
        val panel = if (next.bundleReadOnly) BundlePanel.CLOSED else BundlePanel.OPEN
        val kept = bundleProgress?.takeIf { it.key == key && bundleReadOnly == next.bundleReadOnly }
        return next.copy(bundleProgress = key?.let { kept ?: BundleProgressUiState(it, panel = panel) })
    }

    override fun reduce(state: ChatContract.State, event: ChatContract.Event): ChatContract.State =
        when (event) {
            is ChatContract.Event.ConversationLoaded ->
                state.withBundleProgress(
                    state.copy(sessionHistory = event.window.toUiState(), bundleExpired = event.bundleExpired),
                )

            is ChatContract.Event.BundleExpiryChecked ->
                if (state.bundleExpired == event.expired) state else state.withBundleProgress(state.copy(bundleExpired = event.expired))

            ChatContract.Event.ConversationCleared ->
                ChatContract.State(voiceAvailable = state.voiceAvailable, voiceBar = state.voiceBar, voiceRequestId = state.voiceRequestId)


            is ChatContract.Event.TurnSent ->
                state.copy(
                    loading = true,
                    options = emptyList(),
                    taskChipIds = if (event.clearsChips) emptyList() else state.taskChipIds,
                )

            // 칩을 비운 직후의 빈 조회가 방금 보낸 말풍선의 제목을 지우지 않게 합친다.
            is ChatContract.Event.TaskTitlesLoaded -> state.copy(taskTitles = state.taskTitles + event.titles)

            is ChatContract.Event.TurnReceived ->
                state.copy(
                    loading = false,
                    options = when (val turn = event.turn) {
                        is ChatResponse.Chat -> turn.options
                        is ChatResponse.Proposal, is ChatResponse.Unknown -> emptyList()
                    },
                )

            ChatContract.Event.TurnFailed -> state.copy(loading = false)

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

            is ChatContract.Event.VoiceRequested -> state.copy(voiceRequestId = event.requestId)

            is ChatContract.Event.BundleProgressChanged -> state.copy(bundleProgress = event.progress)

            is ChatContract.Event.EventApplying -> state.copy(applyingEventCardId = event.cardId)

            is ChatContract.Event.EventConfirmChanged -> state.copy(eventConfirm = event.confirm)

            is ChatContract.Event.TaskChipsReplaced -> {
                // 관찰하지 않던 동안의 제목은 낡았을 수 있어, 다시 읽을 때까지 칩도 토큰도 되지 않게 버린다.
                val observed = (state.taskChipIds + state.sessionHistory.history.userTaskIds()).toSet()
                state.copy(taskChipIds = event.ids, taskTitles = state.taskTitles - (event.ids.toSet() - observed))
            }
        }

    /**
     * 이미 대화를 구독 중이면(VM이 살아 있는 재진입) 그대로 둔다. 묶음 만료는 매번 다시 읽는다.
     * 도는 진입은 끊지 않는다 — 끊으면 그것을 기다리던 쪼개기가 창이 서기 전에 풀린다. 회전이면 그대로 두고,
     * 다른 탭에 다녀온 재진입이면 그것이 끝난 뒤 만료를 다시 읽는다.
     */
    private fun enterChat(reentered: Boolean) {
        val running = entryRestoreJob?.takeIf { it.isActive }
        if (running != null && !reentered) return
        entryRestoreJob = viewModelScope.launch {
            running?.join()
            if (windowLimit.value == null) open()
            refreshBundleExpiry()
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
        }
    }

    private fun onTapChip(chip: ChatChip) {
        if (!currentState.emptyConversation) return
        analyticsHelper.logChatChipTapped(chip)
        onSendTurn(chipQuestionText(chip), preset = PRESET_CHIP_QUESTION, arguments = listOf(chip.wire))
    }

    /**
     * 수정 시트 [쪼개기] — 세션 유무는 [onSendTurn]이 처리한다. 진입 준비를 **기다린 뒤** 얹는다: 포인터와 첫
     * 창이 서기 전엔 발화를 쓸 대화가 없다.
     */
    private fun onEnterSplitTarget(requestId: String, itemId: String) {
        viewModelScope.launch {
            entryRestoreJob?.join()
            chatRepository.getSplitTargetTitle(itemId)?.let {
                onSendTurn(splitRequestText(it), preset = PRESET_SPLIT_REQUEST, arguments = listOf(it))
            }
            savedStateHandle[KEY_LAST_REQUEST_ID] = requestId
        }
    }

    private fun onDecideProposal(cardId: String, accept: Boolean) {
        val state = currentState
        val conversationId = state.sessionHistory.conversationId ?: return
        val card = state.findProposalCard(cardId) ?: return
        if (card.decision != null || card.change == ProposalChange.CREATED) return
        val sessionId = card.sessionId ?: state.sessionHistory.serverSessionId ?: return
        launchWrite {
            val decided = if (accept) {
                val application = applyProposal(sessionId, card.toProposal() ?: return@launchWrite)
                // 반영이 쓴 하위 작업은 전부 active다 — 시트에서 체크한 단계만 뒤이어 완료로 돌린다.
                val completedIds = if (application.result is ProposalResult.Applied) {
                    chatRepository.markDone(card.afterSubtasks.filter { it.isDone }.map { it.id })
                } else {
                    emptyList()
                }
                application.created.filter { it.parentId != null && it.id in completedIds }
                    .forEach { analyticsHelper.logCreatedSubtaskCompleted(it) }
                card.copy(decision = application.decision(), deletedAt = application.deletedAt, completedIds = completedIds)
            } else {
                chatRepository.recordProposalResult(sessionId, ProposalResult.Rejected(card.proposalId))
                card.copy(decision = ProposalDecision.REJECTED)
            }
            updateStored(conversationId, decided)
        }
    }

    private fun onUndoProposal(cardId: String) {
        val state = currentState
        val conversationId = state.sessionHistory.conversationId ?: return
        val card = state.findProposalCard(cardId) ?: return
        if (!card.canUndo) return
        val proposal = card.toProposal() ?: return
        val sessionId = card.sessionId ?: state.sessionHistory.serverSessionId ?: return
        launchWrite {
            if (chatRepository.undoProposal(sessionId, proposal, card.deletedAt, card.completedIds)) {
                updateStored(conversationId, card.copy(decision = ProposalDecision.UNDONE))
            }
        }
    }

    /** 거절은 아무것도 바꾸지 않았으므로 결정 전으로 돌리기만 한다 — 다시 결정하면 결과를 덮어쓴다. */
    private fun onReopenProposal(cardId: String) {
        val state = currentState
        val conversationId = state.sessionHistory.conversationId ?: return
        val card = state.findProposalCard(cardId) ?: return
        if (card.decision != ProposalDecision.REJECTED) return
        launchWrite { updateStored(conversationId, card.copy(decision = null)) }
    }

    private fun onEditProposal(intent: ChatContract.Intent.EditProposal) {
        val state = currentState
        val conversationId = state.sessionHistory.conversationId ?: return
        val card = state.findProposalCard(intent.cardId) ?: return
        if (card.decision != null || card.change != ProposalChange.CHANGED) return
        launchWrite { updateStored(conversationId, card.copy(after = intent.after, afterSubtasks = intent.subtasks)) }
    }

    private fun onDecideEventProposal(cardId: String, apply: Boolean) {
        val state = currentState
        val conversationId = state.sessionHistory.conversationId ?: return
        val card = state.findEventCard(cardId) ?: return
        if (card.readOnly) return
        if (apply) {
            if (state.canApply(card)) applyEventCard(conversationId, card, confirmed = false)
            return
        }
        if (card.status != null) return
        val sessionId = card.sessionId ?: state.sessionHistory.serverSessionId ?: return
        launchWrite {
            chatRepository.recordProposalResult(sessionId, ProposalResult.Rejected(card.proposalId))
            updateStored(conversationId, card.copy(status = EventCardStatus.SKIPPED))
        }
    }

    private fun onConfirmEventProposal() {
        if (writeInFlight) return
        val state = currentState
        val confirm = state.eventConfirm ?: return
        dispatch(ChatContract.Event.EventConfirmChanged(null))
        val conversationId = state.sessionHistory.conversationId ?: return
        val card = state.findEventCard(confirm.cardId) ?: return
        // 복구 저장이 끝나도 Room이 확인 버튼보다 늦게 결정 전 상태를 방출할 수 있다.
        if (state.canApply(card) || card.status == EventCardStatus.APPLYING) {
            applyEventCard(conversationId, card, confirmed = true)
        }
    }

    // 결정 전, 실패, 결과 모름(쓰는 중으로 저장됐는데 이 VM이 쓰고 있지 않음)만 적용할 수 있다.
    private fun ChatContract.State.canApply(card: MessageUiState.EventProposalCard): Boolean = when (card.status) {
        null, EventCardStatus.FAILED -> true
        EventCardStatus.APPLYING -> card.id != applyingEventCardId
        EventCardStatus.APPLIED, EventCardStatus.SKIPPED -> false
    }

    /** 쓰기 직전에 카드를 쓰는 중으로 저장한다. 쓰기 도중 앱이 닫히면 그 상태가 남아 결과 모름이 된다. */
    private fun applyEventCard(conversationId: String, card: MessageUiState.EventProposalCard, confirmed: Boolean) {
        val proposal = card.toProposal() ?: return
        val sessionId = card.sessionId ?: currentState.sessionHistory.serverSessionId ?: return
        launchWrite {
            dispatch(ChatContract.Event.EventApplying(card.id))
            updateStored(conversationId, card.copy(status = EventCardStatus.APPLYING, failure = null))
            val result = runCatchingCancellable { applyEventProposal(proposal, confirmed) }
            val confirm = result.getOrNull() as? EventApplyResult.NeedsConfirm
            val settled = result.fold(
                onSuccess = {
                    when (it) {
                        is EventApplyResult.Applied -> {
                            chatRepository.recordProposalResult(
                                sessionId,
                                ProposalResult.EventApplied(card.proposalId, it.written),
                            )
                            card.copy(status = EventCardStatus.APPLIED, failure = null)
                        }
                        is EventApplyResult.NeedsConfirm -> card.copy(status = null, failure = null)
                        EventApplyResult.ReadOnly -> card.copy(status = null, failure = null, readOnly = true)
                    }
                },
                onFailure = { card.copy(status = EventCardStatus.FAILED, failure = it.toEventCardFailure()) },
            )
            val restored = updateStored(conversationId, settled)
            if (restored && confirm != null && currentState.sessionHistory.conversationId == conversationId) {
                dispatch(
                    ChatContract.Event.EventConfirmChanged(
                        EventConfirmUiState(card.id, card.seen, confirm.current.toUiState()),
                    ),
                )
            }
        }
    }

    private fun Throwable.toEventCardFailure(): EventCardFailure = when (this) {
        is SecurityException -> EventCardFailure.PERMISSION
        is EventApplyException -> when (reason) {
            EventApplyException.Reason.CALENDAR_MISSING -> EventCardFailure.CALENDAR_MISSING
            EventApplyException.Reason.EVENT_MISSING -> EventCardFailure.EVENT_MISSING
            EventApplyException.Reason.SYNC_OFF -> EventCardFailure.SYNC_OFF
        }
        else -> EventCardFailure.UNKNOWN
    }

    private suspend fun applyProposal(sessionId: String, proposal: TaskProposal): ProposalApplication {
        val application = chatRepository.applyProposal(sessionId, proposal)
        chatRepository.recordProposalResult(sessionId, application.result)
        application.created.forEach { analyticsHelper.logTaskCreated(it) }
        return application
    }

    private fun ProposalApplication.decision(): ProposalDecision =
        if (result is ProposalResult.Applied) ProposalDecision.APPLIED else ProposalDecision.FAILED

    private suspend fun updateStored(conversationId: String, message: MessageUiState): Boolean {
        val stored = message.toStored()
        return chatRepository.updateMessage(conversationId, stored.messageId, stored.payload)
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
            val ok = runCatchingCancellable {
                reportRepository.submit(sessionId, sessionText, reportType, detailText.orEmpty())
            }.isSuccess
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
     * 않고, 새 대화의 화면 상태도 건드리지 않는다.
     */
    private fun onSendTurn(
        text: String,
        taskIds: List<String> = emptyList(),
        submission: BundleSubmission? = null,
        preset: String? = null,
        arguments: List<String> = emptyList(),
    ) {
        val state = currentState
        // 넘겨받은 뒤 지운 할 일은 제목을 잃어 칩에서 빠졌으므로 토큰으로도 싣지 않는다.
        val referenced = taskIds.filter { state.taskTitles[it] != null }
        if ((text.isBlank() && referenced.isEmpty()) || state.loading) return
        val conversationId = state.sessionHistory.conversationId ?: return
        // 이 턴의 번호(1부터) — 결과 버블·카드 id와 `turn_index`가 함께 쓴다. 새 대화는 0부터 다시 센다.
        val turnSeq = state.sessionHistory.turnSeq + 1
        // 녹음 바는 입력바만 가려 선택지·칩은 듣는 중에도 눌린다. 답을 기다리는 동안 음성 전송은 무시되므로 듣기를 먼저 버린다.
        if (state.voiceBar != null) cancelVoice()
        if (submission != null) logBundleSent(state)
        dispatch(ChatContract.Event.TurnSent(clearsChips = taskIds.isNotEmpty()))
        val message = taskTokenMessage(referenced, text)
        viewModelScope.launch {
            analyticsHelper.logChatTurnSent(
                turnIndex = turnSeq,
                textLength = text.length,
                taskChipCount = referenced.size,
            )
            tti.start(TTI_TURN)
            chatRepository.appendMessage(conversationId, MessageUiState.User(message, preset, arguments).toStored())
            chatRepository.setTurnSeq(conversationId, turnSeq)
            val sessionId = state.sessionHistory.serverSessionId ?: runCatchingCancellable { chatRepository.createSession() }.getOrElse {
                failTurn(conversationId, it)
                return@launch
            }.also {
                // 답보다 먼저 남긴다 — 답이 착지한 직후의 다음 전송이 창보다 앞서 세션을 또 열지 않게.
                chatRepository.setServerSession(conversationId, it)
            }
            val turn = runCatchingCancellable {
                if (submission == null) {
                    chatRepository.sendMessage(sessionId, message)
                } else {
                    chatRepository.submitAnswers(sessionId, submission.questionSetId, submission.answers)
                }
            }.getOrElse { error ->
                // 409·422는 같은 묶음을 다시 보내도 같다 — 24시간 만료도 422로 온다.
                val bundleClosed = submission != null &&
                    (error as? HttpResponseException)?.status in BUNDLE_CLOSING_STATUSES
                if (bundleClosed) {
                    // 묶음을 먼저 닫고 거절된 답을 지운다 — 다시 활성이 된 묶음이 처음부터 읽기 전용으로 착지한다.
                    chatRepository.closeBundle(
                        conversationId,
                        closed = state.activeBundle?.copy(bundleClosed = true)?.toStored(),
                        rejected = MessageUiState.User(text).toStored(),
                    )
                }
                failTurn(conversationId, error, bundleClosed)
                return@launch
            }
            analyticsHelper.logChatTurnReceived(turn, sessionId, turnSeq)
            // 추가 카드는 묻지 않고 받는 즉시 저장한다 — 카드는 [되돌리기]만 남는다. 두 DB는 한 트랜잭션이 못 되므로
            // 카드 행을 먼저 쓰고 반영한다(반영 전에 죽어도 카드 없는 할 일이 남지 않는다). 항목 id는 매퍼가 미리 발급한다.
            val created = (turn as? ChatResponse.Proposal)?.proposals.orEmpty().filter { it.change == ProposalChange.CREATED }
            val events = (turn as? ChatResponse.Proposal)?.events.orEmpty()
            // 연결을 읽지 못하면 쓸 수 있는 카드로 둔다. [적용] 때 유스케이스가 다시 확인한다.
            val eventsReadOnly = events.isNotEmpty() &&
                runCatchingCancellable { calendarEventRepository.isLinkedCalendarWritable() == false }.getOrDefault(false)
            writeAnswer(
                conversationId,
                turnSeq,
                sessionId,
                turn,
                created.associate { it.id to ProposalDecision.APPLIED },
                eventsReadOnly,
            )
            created.forEach { proposal ->
                val decision = applyProposal(sessionId, proposal).decision()
                if (decision != ProposalDecision.APPLIED) {
                    updateStored(conversationId, proposal.toCard(turnSeq, sessionId, decision))
                }
            }
            if (currentState.sessionHistory.conversationId == conversationId) {
                dispatch(ChatContract.Event.TurnReceived(turn))
            }
            tti.end(TTI_TURN, TtiOutcome.SUCCESS)
        }
    }

    /** 말풍선은 묶음 답 문자열로 남고(그리는 모양), 서버에는 질문마다 답 하나를 id로 보낸다. */
    private fun onSubmitBundle() {
        val state = currentState
        if (state.bundleReadOnly) return
        val bundle = state.activeBundle ?: return
        if (bundle.isExpired()) {
            refreshBundleExpiry()
            return
        }
        val questionSetId = bundle.questionSetId ?: return
        val text = state.bundleAnswerText ?: return
        onSendTurn(text, submission = BundleSubmission(questionSetId, state.bundleAnswers()))
    }

    private fun logBundleSent(state: ChatContract.State) {
        val answers = state.bundleProgress?.answers.orEmpty().values
        analyticsHelper.logQuestionBundleSent(
            questionCount = state.activeBundle?.questions?.size ?: 0,
            answeredCount = answers.count { it.answerText() != null },
            writtenCount = answers.count { it is BundleAnswer.Written && it.answerText() != null },
        )
    }

    private suspend fun writeAnswer(
        conversationId: String,
        turnSeq: Int,
        sessionId: String,
        turn: ChatResponse,
        savedProposals: Map<String, ProposalDecision>,
        eventsReadOnly: Boolean,
    ) {
        val text = when (turn) {
            is ChatResponse.Chat -> turn.message
            is ChatResponse.Proposal -> turn.message
            is ChatResponse.Unknown -> UNKNOWN_TURN_TEXT
        }
        val ai = MessageUiState.Ai(
            id = resultId(TURN_RESULT_BASE, turnSeq),
            text = text,
            sessionId = sessionId,
            turnIndex = turnSeq,
            questions = (turn as? ChatResponse.Chat)?.questions.orEmpty().map { question ->
                QuestionUiState(question.id, question.text, question.options.map { QuestionOptionUiState(it.id, it.text) })
            },
            questionSetId = (turn as? ChatResponse.Chat)?.questionSetId,
            receivedAt = clock.millis().takeIf { (turn as? ChatResponse.Chat)?.questionSetId != null },
            briefing = turn.briefing?.toUiState(),
        )
        val cards = when (turn) {
            is ChatResponse.Proposal ->
                turn.proposals.map { it.toCard(turnSeq, sessionId, savedProposals[it.id]) } +
                    turn.events.map { it.toCard(turnSeq, sessionId, eventsReadOnly) }
            is ChatResponse.Chat, is ChatResponse.Unknown -> emptyList()
        }
        chatRepository.appendMessages(conversationId, (listOf(ai) + cards).map { it.toStored() })
    }

    private suspend fun failTurn(
        conversationId: String,
        error: Throwable,
        bundleClosed: Boolean = false,
    ) {
        val status = (error as? HttpResponseException)?.status
        // 발화는 그 대화에 남는다 — 다음 전송이 새 서버 세션을 열어 같은 대화에 잇는다.
        if (status == HttpResponseStatus.NotFound) chatRepository.setServerSession(conversationId, null)
        if (currentState.sessionHistory.conversationId == conversationId) {
            dispatch(ChatContract.Event.TurnFailed)
            val message = when {
                bundleClosed -> uiText(R.string.chat_error_bundle_closed)
                else -> status.toUserMessage()
            }
            setSideEffect(ChatContract.SideEffect.ShowMessage(message))
        }
        analyticsHelper.logChatAiFailed(status)
        tti.end(TTI_TURN, TtiOutcome.FAILURE)
    }

    /** null은 HTTP 응답을 받지 못한 실패다. */
    private fun HttpResponseStatus?.toUserMessage(): UiText = when (this) {
        null -> uiText(R.string.chat_error_offline)
        HttpResponseStatus.TooManyRequests -> uiText(R.string.chat_error_rate_limited)
        HttpResponseStatus.InternalServerError,
        HttpResponseStatus.NotImplemented,
        HttpResponseStatus.BadGateway,
        HttpResponseStatus.ServiceUnavailable,
        HttpResponseStatus.GatewayTimeout,
        -> uiText(R.string.chat_error_server_busy)
        HttpResponseStatus.BadRequest, HttpResponseStatus.UnprocessableEntity -> uiText(R.string.chat_error_bad_request)
        HttpResponseStatus.NotFound -> uiText(R.string.chat_error_session_expired)
        // 묶음이 이미 제출됐거나 새 묶음에 대체됐다.
        HttpResponseStatus.Conflict -> uiText(R.string.chat_error_bundle_closed)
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

private fun ChatContract.State.findProposalCard(id: String): MessageUiState.ProposalCard? =
    sessionHistory.history.filterIsInstance<MessageUiState.ProposalCard>().find { it.id == id }

private fun ChatContract.State.findEventCard(id: String): MessageUiState.EventProposalCard? =
    sessionHistory.history.filterIsInstance<MessageUiState.EventProposalCard>().find { it.id == id }

private fun MessageUiState.reportText(): String? = when (this) {
    is MessageUiState.Ai -> text
    else -> null
}

private fun List<MessageUiState>.userTaskIds(): List<String> =
    filterIsInstance<MessageUiState.User>().flatMap { user ->
        taskTokenSegments(user.text).filterIsInstance<MessageSegment.TaskRef>().map { it.taskId }
    }
private class BundleSubmission(val questionSetId: String, val answers: List<QuestionAnswer>)

/** 질문마다 답 하나 — 답하지 않았거나 공백뿐인 직접 작성은 skip이다([ChatContract.State.bundleAnswerText]와 같은 판정). */
private fun ChatContract.State.bundleAnswers(): List<QuestionAnswer> {
    val answers = bundleProgress?.answers.orEmpty()
    return activeBundle?.questions.orEmpty().mapIndexed { i, question ->
        when (val answer = answers[i]) {
            is BundleAnswer.Option -> QuestionAnswer.Choice(question.id, answer.id)
            else -> answer.answerText()?.let { QuestionAnswer.Text(question.id, it) } ?: QuestionAnswer.Skip(question.id)
        }
    }
}
