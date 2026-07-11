package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.model.Importance
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject

/** SavedStateHandle key for the frozen transcript scrollback (#9 — process-death survival). */
private const val KEY_HISTORY = "chat_history"

/**
 * Restore the frozen transcript scrollback from [SavedStateHandle] on VM (re)creation (#9). On a
 * fresh open this is empty → seed the greeting so the screen never renders blank; on process-death
 * recreation it decodes the persisted [ChatMessage] history (best-effort — a decode failure falls
 * back to the greeting). The live segment (in-progress mode) is intentionally not persisted, so a
 * process death keeps the scrollback but resets any in-progress turn.
 */
private fun restoreInitialHistory(handle: SavedStateHandle): List<ChatMessage> {
    val restored = handle.get<String>(KEY_HISTORY)?.let { json ->
        runCatching { Json.decodeFromString<List<ChatMessage>>(json) }.getOrNull()
    }
    return restored?.takeIf { it.isNotEmpty() } ?: greetingHistory()
}

/**
 * Chat MVI ViewModel (product spec v1 §4~7 · Figma 정본 [Chat] flows). Inherits the project's own
 * [BaseViewModel] (core:common) — no external MVI library. The AI transcript is a fixed mock script
 * ([activeSegment]), but 저장/담기 **persists real todos** [#84]: it is backed by [ChatRepository]
 * (Room = SSOT), which supplies the live Split target candidates (§5 (a)), resolves a
 * context-entered target's title (§5 (b)), and writes the result cards. Per the Figma 정본 the
 * conversation **continues after saving** ([ChatContract.Event.Committed]) rather than dismissing.
 *
 * The transcript is **append-only** (#9): the frozen scrollback lives in
 * [ChatContract.State.history] and each new segment (mode switch / 다시 작성하기 / 저장 후 새 대화)
 * freezes the current segment into it via [freeze]. `history` survives process death through
 * [SavedStateHandle] (encoded on every change, restored in [restoreInitialHistory]).
 *
 * State transitions live only in [reduce] — the single mutation point (#71); [handleIntent] routes
 * each intent to a past-tense fact or a repository call. Chat is a navigation leaf (rendered inside
 * an app-owned sheet): it never navigates and never references another feature. The `itemId` for a
 * context-aware Split arrives via [ChatContract.Intent.Enter]. Because this overlay VM persists
 * across sheet open/close, [onEnter] resets state on every open (see the once-per-open guard in
 * [com.untangle.feature.chat.ChatSheet]).
 */
@HiltViewModel
internal class ChatViewModel @Inject constructor(
    private val repository: ChatRepository,
    private val reportRepository: ReportRepository,
    private val analyticsHelper: AnalyticsHelper,
    private val savedStateHandle: SavedStateHandle,
) : BaseViewModel<ChatContract.State, ChatContract.Intent, ChatContract.Event, ChatContract.SideEffect>(
    ChatContract.State(history = restoreInitialHistory(savedStateHandle)),
) {

    init {
        // Keep the Split target picker fed with the live active todos (§5 (a)) — the SSOT Flow
        // re-emits, so a just-committed subtask parent still shows up in a later Split.
        viewModelScope.launch {
            repository.observeSplitCandidates().collect { candidates ->
                dispatch(ChatContract.Event.SplitCandidatesLoaded(candidates))
            }
        }
        // Persist the frozen scrollback so it survives process death (#9). Only history matters —
        // the live segment is derived and intentionally not restored.
        viewModelScope.launch {
            uiState.map { it.history }.distinctUntilChanged().collect { history ->
                savedStateHandle[KEY_HISTORY] = Json.encodeToString(history)
            }
        }
    }

    override fun handleIntent(intent: ChatContract.Intent) {
        when (intent) {
            is ChatContract.Intent.Enter -> onEnter(intent.itemId)

            is ChatContract.Intent.SelectMode ->
                dispatch(ChatContract.Event.ModeSelected(intent.mode))

            is ChatContract.Intent.Send -> onSend(intent.text)

            is ChatContract.Intent.SelectSplitCandidate ->
                dispatch(ChatContract.Event.SplitCandidateSelected(intent.candidate.id))

            ChatContract.Intent.ConfirmSplitTarget -> onConfirmSplitTarget()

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

            ChatContract.Intent.Regenerate ->
                dispatch(ChatContract.Event.Regenerated)

            is ChatContract.Intent.ThumbsUp -> onThumbsUp(intent.id)

            is ChatContract.Intent.ReportMessage ->
                dispatch(ChatContract.Event.ReportOpened(intent.id))

            is ChatContract.Intent.SubmitReport -> onSubmitReport(intent.typeIndex, intent.detailText)

            ChatContract.Intent.DismissReport ->
                dispatch(ChatContract.Event.ReportClosed)

            ChatContract.Intent.Reset ->
                dispatch(ChatContract.Event.FlowReset)

            ChatContract.Intent.Commit -> onCommit()
        }
    }

    override fun reduce(state: ChatContract.State, event: ChatContract.Event): ChatContract.State =
        when (event) {
            // A mode chip freezes the current segment into history and starts a fresh segment for the
            // picked mode with the chip-entry echo shown (chipEntered = true). Session data
            // (splitCandidates / sessionId) and the thumbs-up set persist across the switch.
            is ChatContract.Event.ModeSelected ->
                ChatContract.State(
                    history = state.freeze(),
                    mode = event.mode,
                    chipEntered = true,
                    splitCandidates = state.splitCandidates,
                    sessionId = state.sessionId,
                    thumbsUpIds = state.thumbsUpIds,
                )

            // A context-entered Split (from a todo's 쪼개기) freezes the current segment and mounts the
            // target — no chip echo (chipEntered = false, fromContext = true).
            is ChatContract.Event.ContextEntered ->
                ChatContract.State(
                    history = state.freeze(),
                    mode = ChatMode.Split,
                    splitTarget = event.title,
                    splitTargetId = event.id,
                    fromContext = true,
                    chipEntered = false,
                    splitCandidates = state.splitCandidates,
                    sessionId = state.sessionId,
                    thumbsUpIds = state.thumbsUpIds,
                )

            is ChatContract.Event.SplitCandidatesLoaded ->
                state.copy(splitCandidates = event.candidates)

            // From idle OR after a save, a typed turn freezes the current segment and starts a fresh
            // brain dump (§4 · 더 필요한 일 → 새 대화). Mid-flow it just fills the current turn.
            is ChatContract.Event.TurnSubmitted ->
                if (state.mode == ChatMode.None || state.committed) {
                    ChatContract.State(
                        history = state.freeze(),
                        mode = ChatMode.BrainDump,
                        chipEntered = false,
                        userText = event.text,
                        splitCandidates = state.splitCandidates,
                        sessionId = state.sessionId,
                        thumbsUpIds = state.thumbsUpIds,
                    )
                } else {
                    state.copy(userText = event.text)
                }

            is ChatContract.Event.SplitCandidateSelected ->
                state.copy(splitPickSelectionId = event.id)

            is ChatContract.Event.SplitTargetConfirmed ->
                state.copy(
                    splitTarget = event.title,
                    splitTargetId = event.id,
                    fromContext = false,
                    splitPickSelectionId = null,
                )

            is ChatContract.Event.ScheduleAnswered ->
                state.copy(questionResolved = true, splitAnswer = event.text)

            is ChatContract.Event.CardToggled ->
                state.copy(uncheckedCardIds = state.uncheckedCardIds.toggle(event.id))

            is ChatContract.Event.CardDetailOpened ->
                state.copy(detailCardId = event.id)

            ChatContract.Event.CardDetailClosed ->
                state.copy(detailCardId = null)

            is ChatContract.Event.CardDraftUpdated ->
                state.copy(cardDrafts = state.cardDrafts + (event.id to event.draft))

            is ChatContract.Event.SessionStarted -> state.copy(sessionId = event.id)

            is ChatContract.Event.ThumbsUpToggled ->
                state.copy(thumbsUpIds = state.thumbsUpIds.toggle(event.id))

            is ChatContract.Event.ReportOpened -> state.copy(reportTargetId = event.id)

            ChatContract.Event.ReportClosed -> state.copy(reportTargetId = null)

            // 처음으로 — full reset back to the idle greeting (history = greeting only, thumbs-up cleared).
            ChatContract.Event.FlowReset ->
                ChatContract.State(
                    history = greetingHistory(),
                    splitCandidates = state.splitCandidates,
                    sessionId = state.sessionId,
                )

            // 다시 작성/정리/쪼개기 — freeze the current result into history and restart the same mode
            // below it (fresh segment awaiting input; Split keeps its target and re-asks the schedule).
            ChatContract.Event.Regenerated -> when (state.mode) {
                ChatMode.BrainDump, ChatMode.QuickAdd, ChatMode.WhatNow ->
                    ChatContract.State(
                        history = state.freeze(),
                        mode = state.mode,
                        chipEntered = false,
                        splitCandidates = state.splitCandidates,
                        sessionId = state.sessionId,
                        thumbsUpIds = state.thumbsUpIds,
                    )
                ChatMode.Split ->
                    ChatContract.State(
                        history = state.freeze(),
                        mode = ChatMode.Split,
                        chipEntered = false,
                        splitTarget = state.splitTarget,
                        splitTargetId = state.splitTargetId,
                        fromContext = state.fromContext,
                        splitCandidates = state.splitCandidates,
                        sessionId = state.sessionId,
                        thumbsUpIds = state.thumbsUpIds,
                    )
                ChatMode.None -> state
            }

            ChatContract.Event.ThinkingStarted -> state.copy(thinking = true, resultVisible = false)

            ChatContract.Event.ResultRevealed -> state.copy(thinking = false, resultVisible = true)

            is ChatContract.Event.Committed ->
                state.copy(
                    committed = true,
                    savedCount = event.count,
                    savedTitle = event.title,
                    detailCardId = null,
                )
        }

    /**
     * Sheet-open init (fired once per open by [com.untangle.feature.chat.ChatSheet]). The overlay VM
     * persists across open/close, so each open starts by clearing leftover state with
     * [ChatContract.Event.FlowReset] (which resets to the greeting and preserves the ambient
     * `splitCandidates`). A non-null [itemId] means the user tapped [쪼개기] on a todo (§5 (b)): it IS
     * the target todo's UUID id (#95), so resolve its title and mount the context card. A null id is
     * a fresh chat.
     */
    private fun onEnter(itemId: String?) {
        dispatch(ChatContract.Event.FlowReset)
        // A fresh session id per sheet open [#91] — generated after the reset (which preserves the
        // old id) so it overwrites it, and before any ContextEntered (which preserves the new id).
        dispatch(ChatContract.Event.SessionStarted(UUID.randomUUID().toString()))
        if (itemId != null) {
            viewModelScope.launch {
                val title = repository.getSplitTargetTitle(itemId) ?: "이 할 일"
                dispatch(ChatContract.Event.ContextEntered(itemId, title))
            }
        }
    }

    /** Split: [이 할 일 쪼개기] — commit the tentatively-checked candidate as the target (§5 (a)). */
    private fun onConfirmSplitTarget() {
        val sel = currentState.splitPickSelection ?: return
        dispatch(ChatContract.Event.SplitTargetConfirmed(sel.id, sel.title))
    }

    /**
     * 👍 tapped on an AI message [#91]: toggle its visual thumbs-up state and, **only when turning
     * on** (not when un-toggling), log a single analytics event. `core:analytics` is injected by the
     * feature convention plugin, so the [AnalyticsHelper] seam is reachable without extra wiring.
     */
    private fun onThumbsUp(id: String) {
        val turningOn = id !in currentState.thumbsUpIds
        dispatch(ChatContract.Event.ThumbsUpToggled(id))
        if (turningOn) analyticsHelper.logEvent(EVENT_THUMBS_UP)
    }

    /**
     * Report modal 제출 [#91] — fire-and-forget POST to the server (no retry queue). The transcript
     * is serialized at submit time with the reported line flagged ([serializeTranscript]); the modal
     * closes immediately ([ChatContract.Event.ReportClosed], optimistic) and the write's success or
     * failure surfaces as a single snackbar via [ChatContract.SideEffect.ReportDone] — the sheet
     * itself stays open. All three failure families collapse to the one failure message
     * ([ReportRepository.submit] returns a Boolean).
     */
    private fun onSubmitReport(typeIndex: Int, detailText: String?) {
        val s = currentState
        val targetId = s.reportTargetId ?: return
        val reportType = ReportType.entries.getOrElse(typeIndex) { ReportType.OTHER }
        val conversationText = serializeTranscript(s.messages, targetId)
        val sessionId = s.sessionId
        dispatch(ChatContract.Event.ReportClosed)
        viewModelScope.launch {
            val ok = reportRepository.submit(sessionId, conversationText, reportType, detailText)
            val message = if (ok) REPORT_SUCCESS_MESSAGE else REPORT_FAILURE_MESSAGE
            setSideEffect(ChatContract.SideEffect.ReportDone(message))
        }
    }

    /**
     * 저장/담기 [#84] — persist the result as real todos, then continue in-conversation (Figma 정본:
     * no dismiss/snackbar [#100]). BrainDump/QuickAdd commit top-level tasks; WhatNow commits its
     * single recommended pick as a top-level task (§8c); Split commits subtasks under
     * [ChatContract.State.splitTargetId] (list order = run order). For card modes the committed values
     * come from each checked card's detail draft (§0.4 수정); WhatNow uses the recommendation directly.
     * The write runs in [viewModelScope]; only after it completes is [ChatContract.Event.Committed]
     * dispatched, so the post-save turns can't race the persistence. An empty check set is a defensive
     * no-op (the card modes only; WhatNow always has its one pick).
     */
    private fun onCommit() {
        val s = currentState
        val items = when (s.mode) {
            ChatMode.WhatNow -> {
                val rec = whatNowRecommendation()
                listOf(
                    CommittedTask(
                        title = rec.taskTitle,
                        memo = null,
                        importance = Importance.MEDIUM,
                        estimatedMinutes = null,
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
                    )
                }
            }
        }
        val parentId = if (s.mode == ChatMode.Split) s.splitTargetId else null
        val raw = if (s.mode == ChatMode.Split) s.splitAnswer else s.userText
        // Post-save copy: QuickAdd/WhatNow echo the saved title; Split names the parent; BrainDump the count.
        val savedTitle = when (s.mode) {
            ChatMode.QuickAdd -> items.firstOrNull()?.title
            ChatMode.Split -> s.splitTarget
            ChatMode.WhatNow -> items.firstOrNull()?.title
            else -> null
        }
        viewModelScope.launch {
            repository.commit(items, parentId, raw)
            dispatch(ChatContract.Event.Committed(items.size, savedTitle))
        }
    }

    /**
     * Input-bar send. From the idle picker / a BD·AD·CV awaiting state this submits the user's turn;
     * during Split's schedule question it submits the typed answer (§5 정본). After a save, typing a
     * new line starts a fresh brain dump (더 필요한 일 → 새 대화) — the [ChatContract.Event.TurnSubmitted]
     * reduce freezes the finished segment into history. Otherwise inert.
     */
    private fun onSend(text: String) {
        val s = currentState
        when {
            // Idle OR post-save: a fresh brain dump (reduce freezes the current segment into history).
            s.committed || s.mode == ChatMode.None -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.BrainDump)
            }
            s.mode == ChatMode.BrainDump && s.userText == null -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.BrainDump)
            }
            s.mode == ChatMode.QuickAdd && s.userText == null -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.QuickAdd)
            }
            s.mode == ChatMode.WhatNow && s.userText == null -> {
                dispatch(ChatContract.Event.TurnSubmitted(text))
                revealAfterThinking(ChatMode.WhatNow)
            }
            // Split: typing answers the schedule question (target chosen, not yet answered).
            s.mode == ChatMode.Split && s.splitTarget != null && !s.questionResolved -> {
                dispatch(ChatContract.Event.ScheduleAnswered(text))
                revealAfterThinking(ChatMode.Split)
            }
            else -> Unit
        }
    }

    /**
     * Show the typing indicator, then after a short delay reveal the result. Guarded on the
     * launching [mode] and the `thinking` flag so a Reset/mode change during the delay does
     * not leak a stale result into the new state.
     */
    private fun revealAfterThinking(mode: ChatMode) {
        dispatch(ChatContract.Event.ThinkingStarted)
        viewModelScope.launch {
            delay(THINKING_MILLIS)
            if (currentState.mode == mode && currentState.thinking) {
                dispatch(ChatContract.Event.ResultRevealed)
            }
        }
    }

    private fun Set<String>.toggle(id: String): Set<String> =
        if (id in this) this - id else this + id

    private companion object {
        /** Mock "AI is thinking" dwell before the result appears. */
        const val THINKING_MILLIS = 1100L

        /** Analytics event for a 👍 on an AI message [#91] (≤40 chars, alnum+underscore, letter-first). */
        const val EVENT_THUMBS_UP = "chat_ai_thumbs_up"

        const val REPORT_SUCCESS_MESSAGE = "신고가 접수됐어요. 소중한 의견 감사합니다"
        const val REPORT_FAILURE_MESSAGE = "전송에 실패했어요. 잠시 후 다시 시도해주세요"
    }
}
