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
import com.untangle.feature.chat.R
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TurnOutcome
import com.untangle.feature.chat.domain.model.appliedTasks
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.constants.DumpIntros
import com.untangle.feature.chat.presentation.contract.constants.Greeting
import com.untangle.feature.chat.presentation.contract.constants.GreetingHistory
import com.untangle.feature.chat.presentation.contract.constants.RestartNotice
import com.untangle.feature.chat.presentation.contract.constants.SplitIntro
import com.untangle.feature.chat.presentation.contract.constants.UNKNOWN_TURN_TEXT
import com.untangle.feature.chat.presentation.contract.constants.dumpSavedText
import com.untangle.feature.chat.presentation.contract.constants.splitMoreText
import com.untangle.feature.chat.presentation.contract.constants.splitRequestText
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.TURN_RESULT_BASE
import com.untangle.feature.chat.presentation.contract.state.dumpCard
import com.untangle.feature.chat.presentation.contract.state.resultId
import com.untangle.feature.chat.presentation.contract.state.splitCard
import com.untangle.feature.chat.presentation.contract.state.toStored
import com.untangle.feature.chat.presentation.contract.state.toTask
import com.untangle.feature.chat.presentation.contract.state.toUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

// 프로세스 데스 복원은 ChatSheet의 rememberSaveable 가드도 함께 복원돼 Enter가 다시 오지 않으므로
// 이 값이 복원 여부의 유일한 표식이다.
private const val KEY_ENTERED = "chat.entered"

/** 대화 엔드포인트 턴의 TTI trace — 이름은 임시(개요 U8 미결). */
private const val TTI_TURN = "chat:turn"

/** 전사를 한 번에 불러오는 행 수(대화 약 15번). 위쪽 끝에 닿으면 이만큼씩 늘린다. */
internal const val TRANSCRIPT_PAGE_SIZE = 30

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class ChatViewModel @Inject constructor(
    private val repository: ChatRepository,
    private val reportRepository: ReportRepository,
    private val analyticsHelper: AnalyticsHelper,
    private val tti: TtiTracker,
    private val savedStateHandle: SavedStateHandle,
) : BaseViewModel<ChatContract.State, ChatContract.Intent, ChatContract.Event, ChatContract.SideEffect>(
    ChatContract.State(),
) {

    private val windowLimit = MutableStateFlow<Int?>(null)

    /**
     * 할 일을 만드는 write는 한 번에 하나 — 저장 CTA에 디바운스가 없고 상태는 write가 **반환된
     * 뒤에야** 서므로 상태만으로는 더블탭을 막을 수 없다(같은 항목이 두 벌 쓰인다).
     */
    private var writeInFlight = false

    /**
     * 진입 준비 — 포인터가 서고 그 대화의 첫 창이 State에 착지할 때까지다. 새 진입은 옛 것을 취소한다.
     */
    private var entryRestoreJob: Job? = null

    init {
        viewModelScope.launch {
            windowLimit.filterNotNull()
                .flatMapLatest { limit ->
                    repository.observeConversation(limit).map { limit to it }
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

        if (savedStateHandle.get<Boolean>(KEY_ENTERED) == true) enterChat()
    }

    override fun handleIntent(intent: ChatContract.Intent) {
        when (intent) {
            ChatContract.Intent.Enter -> onEnter()

            is ChatContract.Intent.SendTurn -> onSendTurn(intent.text)

            is ChatContract.Intent.ThumbsUp -> onThumbsUp(intent.id)

            is ChatContract.Intent.ReportMessage ->
                dispatch(ChatContract.Event.ReportOpened(intent.id, intent.target))

            is ChatContract.Intent.SubmitReport -> onSubmitReport(intent.typeIndex, intent.detailText)

            ChatContract.Intent.DismissReport ->
                dispatch(ChatContract.Event.ReportClosed)

            is ChatContract.Intent.TapDumpChip -> replaceGreeting(
                DumpIntros.getOrElse(intent.introIndex) { DumpIntros.first() },
            )

            ChatContract.Intent.TapSplitChip -> viewModelScope.launch {
                dispatch(ChatContract.Event.SplitChipTapped(repository.homeSnapshot().activeTasks))
                replaceGreeting(SplitIntro)
            }

            is ChatContract.Intent.EnterSplitTarget -> onEnterSplitTarget(intent.itemId)

            is ChatContract.Intent.ToggleDumpItem ->
                currentState.findDumpCard(intent.cardId)?.let { card ->
                    rewrite(card.copy(checked = card.checked.toggle(intent.taskId)))
                }

            is ChatContract.Intent.SaveDumpCard -> onSaveDumpCard(intent.cardId)

            is ChatContract.Intent.SplitMore -> onSplitMore(intent.cardId)

            is ChatContract.Intent.EditSplitCard ->
                currentState.findSplitCard(intent.cardId)?.let { card ->
                    rewrite(card.copy(parent = intent.parent, subtasks = intent.subtasks))
                }

            is ChatContract.Intent.SaveSplitCard -> onSaveSplitCard(intent.cardId)

            ChatContract.Intent.LoadMore -> {
                val limit = windowLimit.value
                if (limit != null && currentState.hasMore) {
                    windowLimit.value = limit + TRANSCRIPT_PAGE_SIZE
                }
            }

            ChatContract.Intent.RequestRestart ->
                dispatch(ChatContract.Event.RestartRequested(visible = true))

            ChatContract.Intent.DismissRestart ->
                dispatch(ChatContract.Event.RestartRequested(visible = false))

            ChatContract.Intent.ConfirmRestart -> onConfirmRestart()
        }
    }

    override fun reduce(state: ChatContract.State, event: ChatContract.Event): ChatContract.State =
        when (event) {
            is ChatContract.Event.ConversationLoaded -> {
                val window = event.window
                val rows = window.messages.mapNotNull { row -> row.toUiState()?.let { row.seq to it } }
                val history = rows.map { it.second }
                state.copy(
                    history = history,
                    historySeqs = rows.map { it.first },
                    hasMore = window.hasMore,
                    conversationId = window.conversationId,
                    aiSessionId = window.serverSessionId,
                    turnSeq = window.turnSeq,
                    // 이어 연 대화인가는 대화가 바뀐 첫 창의 사실이다 — 뒤이은 쓰기의 방출이 다시 세우지 않는다.
                    resumed = if (window.conversationId == state.conversationId) {
                        state.resumed
                    } else {
                        history.any { it is MessageUiState.User }
                    },
                )
            }

            ChatContract.Event.ConversationCleared -> ChatContract.State()

            is ChatContract.Event.EntryResolved -> state.copy(pickTargets = event.candidates)

            ChatContract.Event.TurnSent ->
                state.copy(
                    thinking = true,
                    splitCandidates = null,
                    options = emptyList(),
                    resumed = false,
                )

            is ChatContract.Event.TurnReceived ->
                state.copy(
                    thinking = false,
                    sessionTasks = event.tasks,
                    options = when (val turn = event.turn) {
                        is ChatTurn.Chat -> turn.options
                        is ChatTurn.Tasks -> turn.options
                        is ChatTurn.Unknown -> emptyList()
                    },
                )

            ChatContract.Event.TurnFailed -> state.copy(thinking = false)

            is ChatContract.Event.ThumbsUpToggled ->
                state.copy(thumbsUpIds = state.thumbsUpIds.toggle(event.id))

            is ChatContract.Event.ReportOpened -> state.copy(reportTargetId = event.id, reportTarget = event.target)

            ChatContract.Event.ReportClosed -> state.copy(reportTargetId = null, reportTarget = null)

            is ChatContract.Event.ReportSubmitted ->
                state.copy(reportedIds = state.reportedIds + event.id)

            is ChatContract.Event.SplitChipTapped -> state.copy(splitCandidates = event.candidates)

            is ChatContract.Event.RestartRequested -> state.copy(restartDialog = event.visible)

            // 새 대화의 결과 버블 id(`turn#n`)는 옛 대화와 겹친다 — 피드백 표시를 비우지 않으면 유령 표시가 남는다.
            ChatContract.Event.RestartConfirmed ->
                state.copy(
                    restartDialog = false,
                    options = emptyList(),
                    splitCandidates = null,
                    sessionTasks = emptyList(),
                    thumbsUpIds = emptySet(),
                    reportedIds = emptySet(),
                )
        }

    private fun onEnter() {
        // 오버레이 VM은 시트 close를 넘어 살아남는다 — 직전 오픈에서 결과를 못 보고 나간 턴을 여기서
        // 회수하지 않으면 다음 오픈의 턴 시간에 섞인다.
        tti.cancelAll()
        savedStateHandle[KEY_ENTERED] = true
        enterChat()
    }

    /**
     * 이미 대화를 구독 중이면(VM이 살아 있는 재진입) 그대로 둔다. 칩이 떠 있으면 [쪼개기] 후보만 다시
     * 읽는다 — 시트가 닫혀 있는 동안 할 일이 바뀌었을 수 있다.
     */
    private fun enterChat() {
        entryRestoreJob?.cancel()
        entryRestoreJob = viewModelScope.launch {
            if (windowLimit.value == null) open()
            if (currentState.entryChips) resolveEntry()
        }
    }

    /**
     * 포인터를 세우고(없으면 시드로 새 대화) 구독한 뒤, 그 대화의 창이 State에 착지해야 돌아온다 —
     * 발화는 창이 준 conversationId에만 쓸 수 있다.
     */
    private suspend fun open() {
        val conversationId = repository.observeConversation(1).first()?.conversationId
            ?: repository.startConversation(GreetingHistory.map { it.toStored() })
        windowLimit.value = TRANSCRIPT_PAGE_SIZE
        uiState.first { it.conversationId == conversationId }
    }

    /** 되돌리기 확인 — 새 대화로 옮기고 무슨 일이 있었는지 한 줄 남긴다. 옛 대화 행은 지우지 않는다. */
    private fun onConfirmRestart() {
        if (currentState.thinking) return
        dispatch(ChatContract.Event.RestartConfirmed)
        viewModelScope.launch {
            repository.startConversation((listOf(RestartNotice) + GreetingHistory).map { it.toStored() })
            // 더 불러온 창은 옛 대화의 것이다 — 새 대화는 첫 쪽부터.
            windowLimit.value = TRANSCRIPT_PAGE_SIZE
            resolveEntry()
        }
    }

    /** 칩을 고른 순간 인사는 자리를 안내 문구에 내준다. */
    private fun replaceGreeting(intro: MessageUiState.Ai) {
        val conversationId = currentState.conversationId ?: return
        viewModelScope.launch { repository.replaceMessage(conversationId, Greeting.id, intro.toStored()) }
    }

    /**
     * 홈 카드 [쪼개기] — 세션 유무는 [onSendTurn]이 처리한다. 진입 준비를 **기다린 뒤** 얹는다: 포인터와 첫
     * 창이 서기 전엔 발화를 쓸 대화가 없다.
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
        val conversationId = state.conversationId ?: return
        val card = state.findDumpCard(cardId) ?: return
        val picked = card.items.filter { it.id in card.checked }
        if (picked.isEmpty()) return
        val sessionId = card.sessionId ?: state.aiSessionId ?: return
        launchWrite {
            repository.applyTurn(sessionId, emptyList(), picked.map { it.toTask() })
            updateStored(conversationId, card.copy(saved = true))
            analyticsHelper.logChatCardSaved(
                cardType = CardType.Dump,
                offeredCount = card.items.size,
                savedCount = picked.size,
            )
            picked.forEach { item ->
                analyticsHelper.logTaskCreated(
                    taskId = item.id,
                    source = CardType.Dump,
                    sizeAtCreation = item.estimatedMinutes,
                    titleLength = item.title.length,
                    parentId = null,
                )
            }
            onSendTurn(dumpSavedText(picked.map { it.title }))
        }
    }

    private fun onSplitMore(cardId: String) {
        val state = currentState
        // 전송이 무시되는 동안 잠그면 새 카드 없이 초안만 잃는다.
        if (state.thinking) return
        val card = state.findSplitCard(cardId) ?: return
        rewrite(card.copy(superseded = true))
        analyticsHelper.logChatSplitMoreTapped(taskId = card.parent.id)
        onSendTurn(splitMoreText(card.parent.title))
    }

    /** 카드가 진실 공급원이다 — 시트가 고친 초안을 그대로 반영한다. */
    private fun onSaveSplitCard(cardId: String) {
        val state = currentState
        val conversationId = state.conversationId ?: return
        val card = state.findSplitCard(cardId) ?: return
        val sessionId = card.sessionId ?: state.aiSessionId ?: return
        launchWrite {
            val parent = card.parent
            repository.applyTurn(sessionId, listOfNotNull(card.baseline?.toTask()), listOf(card.toTask()))
            // 반영이 만든 행은 전부 active다 — 체크된 채 저장된 단계만 뒤이어 완료로 돌린다.
            repository.markDone(card.subtasks.filter { it.isDone }.map { it.id })
            updateStored(conversationId, card.copy(saved = true))
            analyticsHelper.logChatCardSaved(
                cardType = CardType.Split,
                offeredCount = card.subtasks.size,
                savedCount = card.subtasks.size,
            )
            analyticsHelper.logTaskSplitSaved(
                taskId = parent.id,
                subtaskCount = card.subtasks.size,
            )
            // 부모는 세지 않는다 — 쪼갤 대상은 이미 기기에 있던 행일 수 있고 반영은 그 둘을 가르지
            // 않는다. 없는 생성을 지어내느니 `task_split_saved.task_id`가 부모를 가리키게 둔다.
            card.subtasks.forEach { subtask ->
                analyticsHelper.logTaskCreated(
                    taskId = subtask.id,
                    source = CardType.Split,
                    sizeAtCreation = null,
                    titleLength = subtask.title.length,
                    parentId = parent.id,
                )
            }
            onSendTurn(dumpSavedText(listOf(parent.title)))
        }
    }

    /** 저장 전 카드의 초안을 고쳐 쓴다 — 화면은 저장소가 다시 방출한 창으로 바뀐다. */
    private fun rewrite(card: MessageUiState) {
        val conversationId = currentState.conversationId ?: return
        viewModelScope.launch { updateStored(conversationId, card) }
    }

    private suspend fun updateStored(conversationId: String, message: MessageUiState) {
        val stored = message.toStored()
        repository.updateMessage(conversationId, stored.messageId, stored.payload)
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
        val sessionText = s.reportTarget?.reportText()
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
     * 턴의 쓰기는 전부 보낸 순간의 대화에 간다 — 답이 늦게 와 그사이 대화가 바뀌어도 새 대화에 섞이지
     * 않고, 새 대화의 화면 상태도 건드리지 않는다.
     */
    private fun onSendTurn(text: String) {
        val state = currentState
        if (text.isBlank() || state.thinking) return
        val conversationId = state.conversationId ?: return
        // 이 턴의 번호(1부터) — 결과 버블·카드 id와 `turn_index`가 함께 쓴다. 새 대화는 0부터 다시 센다.
        val turnSeq = state.turnSeq + 1
        dispatch(ChatContract.Event.TurnSent)
        viewModelScope.launch {
            analyticsHelper.logChatTurnSent(
                turnIndex = turnSeq,
                textLength = text.length,
            )
            tti.start(TTI_TURN)
            repository.appendMessage(conversationId, MessageUiState.User(text).toStored())
            repository.setTurnSeq(conversationId, turnSeq)
            val sessionId = state.aiSessionId ?: when (val opened = repository.createSession()) {
                // 답보다 먼저 남긴다 — 답이 착지한 직후의 다음 전송이 창보다 앞서 세션을 또 열지 않게.
                is ChatOutcome.Success -> opened.value.also { repository.setServerSession(conversationId, it) }
                is ChatOutcome.Failure -> {
                    failTurn(conversationId, opened, sessionExpired = false)
                    return@launch
                }
            }
            // 스냅샷은 전송 **순간에** 뜬다 — 대기 중 사용자가 바꾼 내용을 싣기 위해서다.
            val sent = repository.sessionTasks()
            when (val outcome = repository.chat(sessionId, text, sent)) {
                is ChatOutcome.Success -> {
                    val turn = outcome.value
                    val tasks = if (turn is ChatTurn.Tasks) {
                        repository.applyTurn(sessionId, sent, turn.appliedTasks())
                    } else {
                        currentState.sessionTasks
                    }
                    writeAnswer(conversationId, turnSeq, sessionId, sent, turn)
                    if (currentState.conversationId == conversationId) {
                        dispatch(ChatContract.Event.TurnReceived(turn, tasks))
                    }
                    tti.end(TTI_TURN, TtiOutcome.SUCCESS)
                }
                is ChatOutcome.Failure -> failTurn(
                    conversationId,
                    outcome,
                    sessionExpired = outcome.status == HttpResponseStatus.NotFound,
                )
            }
        }
    }

    private suspend fun writeAnswer(
        conversationId: String,
        turnSeq: Int,
        sessionId: String,
        sent: List<Task>,
        turn: ChatTurn,
    ) {
        val text = when (turn) {
            is ChatTurn.Chat -> turn.message
            is ChatTurn.Tasks -> turn.message
            is ChatTurn.Unknown -> UNKNOWN_TURN_TEXT
        }
        repository.appendMessage(
            conversationId,
            MessageUiState.Ai(resultId(TURN_RESULT_BASE, turnSeq), text).toStored(),
        )
        if (turn !is ChatTurn.Tasks) return
        when (turn.outcome) {
            TurnOutcome.DUMPED -> dumpCard(turn, turnSeq, sessionId)?.let {
                repository.appendMessage(conversationId, it.toStored())
            }
            TurnOutcome.SPLIT -> splitCard(turn, turnSeq, sessionId, sent)?.let {
                repository.appendMessage(conversationId, it.toStored())
            }
            TurnOutcome.UNKNOWN -> Unit
        }
    }

    private suspend fun failTurn(
        conversationId: String,
        failure: ChatOutcome.Failure,
        sessionExpired: Boolean,
    ) {
        // 발화는 그 대화에 남는다 — 다음 전송이 새 서버 세션을 열어 같은 대화에 잇는다.
        if (sessionExpired) repository.setServerSession(conversationId, null)
        if (currentState.conversationId == conversationId) {
            dispatch(ChatContract.Event.TurnFailed)
            setSideEffect(ChatContract.SideEffect.ShowMessage(failure.toUserMessage()))
        }
        analyticsHelper.logChatAiFailed(failure = failure)
        tti.end(TTI_TURN, TtiOutcome.FAILURE)
    }

    private fun ChatOutcome.Failure.toUserMessage(): UiText = when (status) {
        null -> uiText(R.string.chat_error_offline)
        HttpResponseStatus.TooManyRequests -> uiText(
            if (quotaExceeded) R.string.chat_error_quota_exceeded else R.string.chat_error_rate_limited,
        )
        HttpResponseStatus.InternalServerError,
        HttpResponseStatus.NotImplemented,
        HttpResponseStatus.BadGateway,
        HttpResponseStatus.ServiceUnavailable,
        HttpResponseStatus.GatewayTimeout,
        -> uiText(R.string.chat_error_server_busy)
        HttpResponseStatus.BadRequest, HttpResponseStatus.UnprocessableEntity -> uiText(R.string.chat_error_bad_request)
        HttpResponseStatus.NotFound -> uiText(R.string.chat_error_session_expired)
        HttpResponseStatus.Unauthorized, HttpResponseStatus.Forbidden -> uiText(R.string.chat_error_unauthorized)
        else -> uiText(R.string.chat_error_unknown)
    }

    private fun Set<String>.toggle(id: String): Set<String> =
        if (id in this) this - id else this + id

    private companion object {
        /** Analytics event for a 👍 on an AI message (≤40 chars, alnum+underscore, letter-first). */
        const val EVENT_THUMBS_UP = "chat_ai_thumbs_up"
    }
}

/**
 * 히스토리 뒤에 붙는 **live 마커** — 저장하지 않는다. 순수 함수(같은 state → 같은 리스트)라
 * 렌더마다 재계산해도 안전하고, 새 턴을 세우는 reduce 분기가 마커를 따로 지울 필요가 없다.
 */
internal fun activeSegment(state: ChatContract.State): List<MessageUiState> = buildList {
    if (state.thinking) add(MessageUiState.Typing)
}

private fun ChatContract.State.findDumpCard(id: String): MessageUiState.DumpCard? =
    history.filterIsInstance<MessageUiState.DumpCard>().find { it.id == id }

private fun ChatContract.State.findSplitCard(id: String): MessageUiState.SplitCard? =
    history.filterIsInstance<MessageUiState.SplitCard>().find { it.id == id }

private fun MessageUiState.reportText(): String? = when (this) {
    is MessageUiState.DumpCard -> items.joinToString("\n") { "- ${it.title}" }
    is MessageUiState.SplitCard -> (listOf(parent.title) + subtasks.map { "- ${it.title}" }).joinToString("\n")
    is MessageUiState.Ai -> text
    else -> null
}
