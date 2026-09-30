package com.untangle.feature.onboarding.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiOutcome
import com.untangle.core.analytics.tti.TtiStage
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.onboarding.R
import com.untangle.feature.onboarding.domain.model.ChatOutcome
import com.untangle.feature.onboarding.domain.model.ChatTurn
import com.untangle.feature.onboarding.domain.model.ReportType
import com.untangle.feature.onboarding.domain.model.SessionTurn
import com.untangle.feature.onboarding.domain.model.TurnOutcome
import com.untangle.feature.onboarding.domain.model.appliedTasks
import com.untangle.feature.onboarding.domain.repository.OnboardingRepository
import com.untangle.feature.onboarding.domain.repository.ReportRepository
import com.untangle.feature.onboarding.presentation.contract.OnboardingContract.Event
import com.untangle.feature.onboarding.presentation.contract.OnboardingContract.Intent
import com.untangle.feature.onboarding.presentation.contract.OnboardingContract.SideEffect
import com.untangle.feature.onboarding.presentation.contract.OnboardingContract.State
import com.untangle.feature.onboarding.presentation.contract.constants.Done
import com.untangle.feature.onboarding.presentation.contract.constants.GreetingHistory
import com.untangle.feature.onboarding.presentation.contract.constants.OnboardingPick
import com.untangle.feature.onboarding.presentation.contract.constants.splitRequestText
import com.untangle.feature.onboarding.presentation.contract.state.MessageUiState
import com.untangle.feature.onboarding.presentation.contract.state.ReportTargetUiState
import com.untangle.feature.onboarding.presentation.contract.state.dumpCard
import com.untangle.feature.onboarding.presentation.contract.state.resultBubble
import com.untangle.feature.onboarding.presentation.contract.state.splitCard
import com.untangle.feature.onboarding.presentation.contract.state.sessionId
import com.untangle.feature.onboarding.presentation.contract.state.turnIndex
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val ONBOARDING_TURN_RETRIES = 1

private const val NANOS_PER_MILLI = 1_000_000L

@HiltViewModel
internal class OnboardingViewModel @Inject constructor(
    private val onboardingRepository: OnboardingRepository,
    private val reportRepository: ReportRepository,
    private val analyticsHelper: AnalyticsHelper,
    private val tti: TtiTracker,
    private val attributionTracker: AttributionTracker,
) : BaseViewModel<State, Intent, Event, SideEffect>(State(history = GreetingHistory)) {

    // System.nanoTime: 벽시계는 시각 보정에 점프하고 SystemClock은 JVM 유닛 테스트에서 던진다.
    private val startedAt = nowMs()
    private var savedCount = 0

    // 저장 CTA에 디바운스가 없고 잠금 상태는 write가 반환된 뒤에야 서므로 상태만으로는 더블탭을 못 막는다.
    private var writeInFlight = false

    init {
        analyticsHelper.logOnboardingChatEntered()
        // 플래그 기록 실패가 대화를 막으면 안 된다 — 최악은 다음 실행에 한 번 더 강제되는 것이다.
        viewModelScope.launch { runCatchingCancellable { onboardingRepository.setOnboardingChatDone() } }
    }

    override fun handleIntent(intent: Intent) {
        when (intent) {
            is Intent.SendTurn -> onSendTurn(intent.text)
            is Intent.Pick -> onSendTurn(splitRequestText(intent.pick.title), intent.pick)
            is Intent.ToggleDumpItem -> dispatch(Event.DumpItemToggled(intent.cardId, intent.taskId))
            is Intent.SaveDumpCard -> onSaveDumpCard(intent.cardId)
            is Intent.SaveSplitCard -> onSaveSplitCard(intent.cardId)
            Intent.GoHome -> onGoHome()
            is Intent.ThumbsUp -> onThumbsUp(intent.target)
            is Intent.ReportMessage -> dispatch(Event.ReportOpened(intent.target))
            is Intent.SubmitReport -> onSubmitReport(intent.typeIndex, intent.detailText)
            Intent.DismissReport -> dispatch(Event.ReportClosed)
        }
    }

    override fun reduce(state: State, event: Event): State = when (event) {
        is Event.TurnSent -> state.copy(
            history = state.history + MessageUiState.User(event.text),
            turnSeq = state.turnSeq + 1,
            loading = true,
            stuck = false,
            options = emptyList(),
        )

        is Event.TurnReceived -> {
            val turn = event.turn
            val card = (turn as? ChatTurn.Tasks)?.let {
                when (it.outcome) {
                    TurnOutcome.DUMPED -> dumpCard(it, event.turnSeq, event.sessionId)
                    TurnOutcome.SPLIT -> splitCard(it, event.turnSeq, event.sessionId)
                    TurnOutcome.UNKNOWN -> null
                }
            }
            state.copy(
                history = state.history + listOfNotNull(resultBubble(event.turnSeq, event.sessionId, turn), card),
                serverSessionId = event.sessionId,
                loading = false,
                options = when (turn) {
                    is ChatTurn.Chat -> turn.options
                    is ChatTurn.Tasks -> turn.options
                    is ChatTurn.Unknown -> emptyList()
                },
            )
        }

        Event.TurnFailed -> state.copy(loading = false, stuck = true)

        is Event.DumpItemToggled -> state.copy(
            history = state.history.map {
                if (it is MessageUiState.DumpCard && it.id == event.cardId) {
                    it.copy(checked = it.checked.toggle(event.taskId))
                } else {
                    it
                }
            },
        )

        is Event.CardSaved -> {
            val history = state.history.map {
                when {
                    it is MessageUiState.DumpCard && it.id == event.cardId -> it.copy(saved = true)
                    it is MessageUiState.SplitCard && it.id == event.cardId -> it.copy(saved = true)
                    else -> it
                }
            }
            state.copy(history = if (state.done) history else history + Done)
        }

        is Event.ThumbsUpToggled -> state.copy(thumbsUpIds = state.thumbsUpIds.toggle(event.id))

        is Event.ReportOpened -> state.copy(reportTarget = event.target)

        Event.ReportClosed -> state.copy(reportTarget = null)

        is Event.ReportSubmitted -> state.copy(reportedIds = state.reportedIds + event.id)
    }

    /**
     * 재시도 횟수는 지역 루프가 고정한다 — 상태를 보고 재호출하면 리듀서 왕복 어딘가에서 루프가 열린다.
     * trace와 `chat_ai_failed`는 재시도를 통틀어 최종 1회다(뜻이 "요청 1건"이 아니라 "이 턴이 실패했다").
     */
    private fun onSendTurn(text: String, pick: OnboardingPick? = null) {
        val state = currentState
        if (text.isBlank() || state.loading || state.done) return
        if (state.turnSeq == 0) analyticsHelper.logOnboardingPick(pick, pick?.title?.length ?: text.length)
        val turnSeq = state.turnSeq + 1
        dispatch(Event.TurnSent(text))
        viewModelScope.launch {
            analyticsHelper.logChatTurnSent(turnIndex = turnSeq, textLength = text.length)
            tti.start(TTI_TURN)
            var outcome: ChatOutcome<SessionTurn> = onboardingRepository.send(text)
            for (attempt in 2..ONBOARDING_TURN_RETRIES + 1) {
                if (outcome is ChatOutcome.Success) break
                tti.stage(TTI_TURN, TtiStage.RETRY, mapOf("attempt" to attempt.toString()))
                outcome = onboardingRepository.send(text)
            }
            when (val result = outcome) {
                is ChatOutcome.Success -> {
                    val (sessionId, turn) = result.value
                    analyticsHelper.logChatTurnReceived(turn, sessionId, turnSeq)
                    if (turn is ChatTurn.Tasks) {
                        val created = onboardingRepository.applyTurn(sessionId, turn.appliedTasks())
                        created.forEach { analyticsHelper.logTaskCreated(it, turn.outcome.cardTypeOrNull()) }
                    }
                    dispatch(Event.TurnReceived(turnSeq, sessionId, turn))
                    tti.end(TTI_TURN, TtiOutcome.SUCCESS)
                }
                is ChatOutcome.Failure -> {
                    dispatch(Event.TurnFailed)
                    setSideEffect(SideEffect.ShowMessage(result.toUserMessage()))
                    analyticsHelper.logChatAiFailed(result)
                    tti.end(TTI_TURN, TtiOutcome.FAILURE)
                }
            }
        }
    }

    private fun onSaveDumpCard(cardId: String) {
        val card = currentState.history.filterIsInstance<MessageUiState.DumpCard>()
            .find { it.id == cardId } ?: return
        if (card.saved) return
        val picked = card.items.filter { it.id in card.checked }
        if (picked.isEmpty()) return
        launchWrite {
            val created = onboardingRepository.applyTurn(card.sessionId, picked)
            created.forEach { analyticsHelper.logTaskCreated(it, CardType.Dump) }
            savedCount += picked.size
            dispatch(Event.CardSaved(card.id))
            analyticsHelper.logChatCardSaved(CardType.Dump, offeredCount = card.items.size, savedCount = picked.size)
        }
    }

    private fun onSaveSplitCard(cardId: String) {
        val card = currentState.history.filterIsInstance<MessageUiState.SplitCard>()
            .find { it.id == cardId } ?: return
        if (card.saved) return
        val parent = card.parent
        launchWrite {
            val created = onboardingRepository.applyTurn(card.sessionId, listOf(parent))
            created.forEach { analyticsHelper.logTaskCreated(it, CardType.Split) }
            savedCount += 1 + parent.subtasks.size
            dispatch(Event.CardSaved(card.id))
            analyticsHelper.logChatCardSaved(
                CardType.Split,
                offeredCount = parent.subtasks.size,
                savedCount = parent.subtasks.size,
            )
            analyticsHelper.logTaskSplitSaved(taskId = parent.id, subtaskCount = parent.subtasks.size)
        }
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

    private fun onGoHome() {
        analyticsHelper.logOnboardingCompleted(savedCount = savedCount, elapsedMs = nowMs() - startedAt)
        attributionTracker.trackTutorialCompleted()
        setSideEffect(SideEffect.NavigateHome)
    }

    private fun onThumbsUp(target: ReportTargetUiState) {
        val turningOn = target.turnId !in currentState.thumbsUpIds
        dispatch(Event.ThumbsUpToggled(target.turnId))
        if (turningOn) analyticsHelper.logChatAiThumbsUp(target.message.sessionId, target.message.turnIndex)
    }

    /**
     * `sessionId`는 서버 AI 세션 id여야 한다 — 다른 값이면 백엔드가 404로 거절한다(AI 턴 전이면 null, 서버 수용).
     * 접수됐을 때만 표시를 남겨 실패 뒤 재신고를 허용한다.
     */
    private fun onSubmitReport(typeIndex: Int, detailText: String?) {
        val state = currentState
        val target = state.reportTarget ?: return
        val reportType = ReportType.entries.getOrElse(typeIndex) { ReportType.OTHER }
        val sessionText = target.message.reportText()
        val sessionId = target.message.sessionId?.takeIf { it.isNotBlank() }
        val turnIndex = target.message.turnIndex
        dispatch(Event.ReportClosed)
        viewModelScope.launch {
            val ok = reportRepository.submit(sessionId, sessionText, reportType, detailText.orEmpty())
            if (ok) {
                dispatch(Event.ReportSubmitted(target.turnId))
                analyticsHelper.logChatReportSubmitted(sessionId, turnIndex, reportType)
            }
            setSideEffect(
                SideEffect.ShowMessage(
                    uiText(if (ok) R.string.onboarding_report_submit_success else R.string.onboarding_report_submit_failure),
                ),
            )
        }
    }

    private fun nowMs(): Long = System.nanoTime() / NANOS_PER_MILLI

    private fun ChatOutcome.Failure.toUserMessage(): UiText = when (status) {
        null -> uiText(R.string.onboarding_error_offline)
        HttpResponseStatus.TooManyRequests -> uiText(
            if (quotaExceeded) R.string.onboarding_error_quota_exceeded else R.string.onboarding_error_rate_limited,
        )
        HttpResponseStatus.InternalServerError,
        HttpResponseStatus.NotImplemented,
        HttpResponseStatus.BadGateway,
        HttpResponseStatus.ServiceUnavailable,
        HttpResponseStatus.GatewayTimeout,
        -> uiText(R.string.onboarding_error_server_busy)
        HttpResponseStatus.BadRequest, HttpResponseStatus.UnprocessableEntity ->
            uiText(R.string.onboarding_error_bad_request)
        HttpResponseStatus.NotFound -> uiText(R.string.onboarding_error_session_expired)
        HttpResponseStatus.Unauthorized, HttpResponseStatus.Forbidden -> uiText(R.string.onboarding_error_unauthorized)
        else -> uiText(R.string.onboarding_error_unknown)
    }

    private fun Set<String>.toggle(id: String): Set<String> = if (id in this) this - id else this + id
}

private fun MessageUiState.reportText(): String? = when (this) {
    is MessageUiState.DumpCard -> items.joinToString("\n") { "- ${it.title}" }
    is MessageUiState.SplitCard -> (listOf(parent.title) + parent.subtasks.map { "- ${it.title}" }).joinToString("\n")
    else -> null
}
