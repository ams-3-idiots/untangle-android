package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.model.Importance
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.ReportType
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
 * [BaseViewModel] (core:common) — no external MVI library. The AI transcript is now a **real backend
 * conversation** [#120]: the four flows call [ChatRepository] (dump / single-add / decompose /
 * suggest), whose results ([DecomposeResult] etc.) fill the result bubble ([ChatContract.State
 * .assistantText]) and result cards ([ChatContract.State.resultCards]); the framing prompts stay
 * scripted. 저장/담기 still **persists real todos** [#84]; for a chip-entered Split it first writes
 * the typed task-to-split as a new todo target (§5 write-first, #117), a context-entered Split
 * resolves the target's title (§5 (b)). Per the Figma 정본 the conversation **continues after saving**
 * ([ChatContract.Event.Committed]) rather than dismissing.
 *
 * The transcript is **append-only** (#9): the frozen scrollback lives in [ChatContract.State.history]
 * and each new segment (mode switch / 다시 작성하기 / 저장 후 새 대화 / an answered Split question)
 * freezes the current segment into it via [freeze]. `history` survives process death through
 * [SavedStateHandle] (encoded on every change, restored in [restoreInitialHistory]).
 *
 * State transitions live only in [reduce] — the single mutation point (#71); [handleIntent] routes
 * each intent to a past-tense fact or a repository call. AI calls run on [viewModelScope]; the result
 * is applied through a reveal event only if the mode/`thinking` guard still holds (so a mode switch
 * during the await can't leak a stale result). Chat is a navigation leaf (rendered inside an app-owned
 * sheet): it never navigates and never references another feature. Because this overlay VM persists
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
        // Persist the frozen scrollback so it survives process death (#9). Only history matters —
        // the live segment is derived and intentionally not restored.
        viewModelScope.launch {
            uiState.map { it.history }.distinctUntilChanged().collect { history ->
                savedStateHandle[KEY_HISTORY] = Json.encodeToString(history)
            }
        }

        // 사용자 이름은 datastore가 SSOT (#129 인사말 개인화): Flow 관찰만으로 상태에 반영한다 —
        // 인사 버블은 렌더 시점에 이 값으로 카피만 치환한다(히스토리 시드 불변, greetingText 참조).
        viewModelScope.launch {
            repository.observeUserName().collect { name ->
                dispatch(ChatContract.Event.UserNameChanged(name))
            }
        }
    }

    override fun handleIntent(intent: ChatContract.Intent) {
        when (intent) {
            is ChatContract.Intent.Enter -> onEnter(intent.itemId)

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
            // (sessionId), the feedback sets (👍 thumbsUpIds + 신고 완료 reportedIds, #134) and the
            // userName snapshot (#129) persist across the switch — every fresh-State construction
            // below carries them, so a segment restart can never silently drop the loaded name
            // (greeting personalization) or un-mark feedback the user already gave on frozen turns.
            is ChatContract.Event.ModeSelected ->
                ChatContract.State(
                    history = state.freeze(),
                    mode = event.mode,
                    chipEntered = true,
                    sessionId = state.sessionId,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                )

            // A context-entered Split (from a todo's 쪼개기) freezes the current segment, mounts the
            // target and starts thinking (the decompose call fires from onEnter) — no chip echo.
            is ChatContract.Event.ContextEntered ->
                ChatContract.State(
                    history = state.freeze(),
                    mode = ChatMode.Split,
                    splitTarget = event.title,
                    splitTargetId = event.id,
                    fromContext = true,
                    chipEntered = false,
                    thinking = true,
                    sessionId = state.sessionId,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                )

            // Chip-entered Split write-first (#117): the typed task-to-split was persisted → freeze the
            // write-prompt segment, seed the typed target as a frozen user echo, and start thinking
            // (the decompose call fires from onSend). chipEntered = false so the echo isn't re-derived.
            is ChatContract.Event.SplitTargetCreated ->
                ChatContract.State(
                    history = state.freeze() + ChatMessage.User(event.title),
                    mode = ChatMode.Split,
                    splitTarget = event.title,
                    splitTargetId = event.id,
                    fromContext = false,
                    chipEntered = false,
                    thinking = true,
                    sessionId = state.sessionId,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                )

            // From idle OR after a save, a typed turn freezes the current segment and starts a fresh
            // brain dump (§4 · 더 필요한 일 → 새 대화). Mid-flow it just fills the current turn.
            is ChatContract.Event.TurnSubmitted ->
                if (state.mode == ChatMode.None || state.committed) {
                    ChatContract.State(
                        history = state.freeze(),
                        mode = ChatMode.BrainDump,
                        chipEntered = false,
                        userText = event.text,
                        sessionId = state.sessionId,
                        thumbsUpIds = state.thumbsUpIds,
                        reportedIds = state.reportedIds,
                        userName = state.userName,
                    )
                } else {
                    state.copy(userText = event.text)
                }

            // A Split decompose was continued: freeze the answered question turn, echo the user's
            // answer into history, clear the result and start thinking for the next turn.
            is ChatContract.Event.SplitContinued ->
                state.copy(
                    history = state.freeze() + ChatMessage.User(event.text),
                    assistantText = null,
                    resultCards = emptyList(),
                    splitOptions = emptyList(),
                    resultVisible = false,
                    thinking = true,
                )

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

            // 신고가 서버에 접수됐다 (#134) — 그 메시지의 👎를 완료(검정 bold)로 표시한다. 실패한
            // 제출은 이 이벤트를 내지 않으므로 행은 그대로 남아 재시도할 수 있다.
            is ChatContract.Event.ReportSubmitted ->
                state.copy(reportedIds = state.reportedIds + event.id)

            // 처음으로 — full reset back to the idle greeting (history = greeting only, 피드백 세트
            // [👍/신고 완료] cleared). The userName snapshot survives (#129) — onEnter dispatches this
            // every open, and dropping it would momentarily de-personalize the greeting until the
            // flow re-emits.
            ChatContract.Event.FlowReset ->
                ChatContract.State(
                    history = greetingHistory(),
                    sessionId = state.sessionId,
                    userName = state.userName,
                )

            // 다시 작성/정리/쪼개기 — freeze the current result into history and re-run the mode below it.
            // BD/AD/CV reset to awaiting input (the re-send re-runs the AI); Split re-runs the decompose
            // immediately (thinking = true; onRegenerate fires the continue call).
            ChatContract.Event.Regenerated -> when (state.mode) {
                ChatMode.BrainDump, ChatMode.QuickAdd, ChatMode.WhatNow ->
                    ChatContract.State(
                        history = state.freeze(),
                        mode = state.mode,
                        chipEntered = false,
                        sessionId = state.sessionId,
                        thumbsUpIds = state.thumbsUpIds,
                        reportedIds = state.reportedIds,
                        userName = state.userName,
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
                        sessionId = state.sessionId,
                        thumbsUpIds = state.thumbsUpIds,
                        reportedIds = state.reportedIds,
                        userName = state.userName,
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
                )

            // A card-bearing AI result arrived (BrainDump/QuickAdd/Split). A Split question turn has
            // cards.isEmpty() + options non-empty → resultVisible stays false (only the option chips show).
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

            // The AI call failed: drop the typing indicator so the user can retry (the message bubble
            // and any Split target stay in place). The error is surfaced as a one-shot snackbar.
            ChatContract.Event.AiFailed -> state.copy(thinking = false)

            is ChatContract.Event.Committed ->
                state.copy(
                    committed = true,
                    savedCount = event.count,
                    savedTitle = event.title,
                    detailCardId = null,
                )

            // datastore SSOT의 사용자 이름이 방출/변경됐다 (#129) — 인사말 렌더 카피에 반영.
            is ChatContract.Event.UserNameChanged -> state.copy(userName = event.name)
        }

    /**
     * Sheet-open init (fired once per open by [com.untangle.feature.chat.ChatSheet]). The overlay VM
     * persists across open/close, so each open starts by clearing leftover state with
     * [ChatContract.Event.FlowReset]. A non-null [itemId] means the user tapped [쪼개기] on a todo
     * (§5 (b)): it IS the target todo's UUID id (#95), so resolve its title, mount the context and
     * start the decompose. A null id is a fresh chat.
     */
    private fun onEnter(itemId: String?) {
        dispatch(ChatContract.Event.FlowReset)
        // A fresh report session id per sheet open [#91] — generated after the reset (which preserves
        // the old id) so it overwrites it, and before any ContextEntered (which preserves the new id).
        dispatch(ChatContract.Event.SessionStarted(UUID.randomUUID().toString()))
        if (itemId != null) {
            viewModelScope.launch {
                val title = repository.getSplitTargetTitle(itemId) ?: "이 할 일"
                dispatch(ChatContract.Event.ContextEntered(itemId, title))
                handleDecompose { repository.startDecompose(title, instruction = null) }
            }
        }
    }

    /**
     * 👍 tapped on an AI message [#91]: toggle its visual thumbs-up state and, **only when turning
     * on** (not when un-toggling), log a single analytics event.
     */
    private fun onThumbsUp(id: String) {
        val turningOn = id !in currentState.thumbsUpIds
        dispatch(ChatContract.Event.ThumbsUpToggled(id))
        if (turningOn) analyticsHelper.logEvent(EVENT_THUMBS_UP)
    }

    /**
     * Report modal 제출 [#91], wired to the real `POST report` [#120]. Fire-and-forget POST (no retry
     * queue). The transcript is serialized at submit time with the reported line flagged
     * ([serializeTranscript]) and sent as `sessionText`; `content` is the required non-blank body —
     * the user's detail, or the reason label as a fallback (the server rejects an empty content). The
     * modal closes immediately ([ChatContract.Event.ReportClosed], optimistic) and the result surfaces
     * as one snackbar via [ChatContract.SideEffect.ReportDone] — the sheet itself stays open.
     *
     * On a **server-accepted** submit the reported message id is also marked
     * ([ChatContract.Event.ReportSubmitted], #134) so its 👎 renders the 완료 표시; a failed submit
     * marks nothing and only shows the failure snackbar, leaving the row tappable for a retry.
     */
    private fun onSubmitReport(typeIndex: Int, detailText: String?) {
        val s = currentState
        val targetId = s.reportTargetId ?: return
        val reportType = ReportType.entries.getOrElse(typeIndex) { ReportType.OTHER }
        val sessionText = serializeTranscript(s.messages, targetId)
        val content = detailText ?: REPORT_TYPE_OPTIONS.getOrElse(typeIndex) { "기타" }
        val sessionId = s.sessionId.ifBlank { null }
        dispatch(ChatContract.Event.ReportClosed)
        viewModelScope.launch {
            val ok = reportRepository.submit(sessionId, sessionText, reportType, content)
            if (ok) dispatch(ChatContract.Event.ReportSubmitted(targetId))
            val message = if (ok) REPORT_SUCCESS_MESSAGE else REPORT_FAILURE_MESSAGE
            setSideEffect(ChatContract.SideEffect.ReportDone(message))
        }
    }

    /**
     * 저장/담기 [#84] — persist the result cards as real todos, then continue in-conversation (Figma
     * 정본: no dismiss/snackbar [#100]). BrainDump/QuickAdd commit top-level tasks; WhatNow commits its
     * single recommended pick as a top-level task (§8c); Split commits subtasks under
     * [ChatContract.State.splitTargetId] (list order = run order). For card modes the committed values
     * come from each checked card's detail draft (§0.4 수정) seeded with the AI card's own values;
     * WhatNow uses the recommendation directly. The write runs in [viewModelScope]; only after it
     * completes is [ChatContract.Event.Committed] dispatched. An empty check set / missing pick is a
     * defensive no-op.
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
        val raw = if (s.mode == ChatMode.Split) s.splitTarget else s.userText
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
     * Input-bar send / option-chip tap. From the idle picker / a BD·AD·CV awaiting-or-failed state this
     * starts (or retries) the turn; for a chip-entered Split with no target yet it persists the typed
     * task-to-split (write-first, #117) then starts the decompose; while a Split conversation is open
     * it continues the decompose (a picked option or a typed answer). Inert while a call is in flight
     * ([thinking]) or a result is already shown (use 다시 작성하기).
     */
    private fun onSend(text: String) {
        val s = currentState
        when {
            // Idle OR post-save: a fresh brain dump (reduce freezes the current segment into history).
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

            // Split write-first (#117): no target yet → persist the typed task as a new active
            // top-level todo, then start the decompose against it.
            s.mode == ChatMode.Split && s.splitTarget == null -> {
                viewModelScope.launch {
                    val id = repository.addSplitTarget(text)
                    dispatch(ChatContract.Event.SplitTargetCreated(id, text))
                    handleDecompose { repository.startDecompose(text, instruction = null) }
                }
            }

            // Split conversation open: continue the decompose (picked option / typed answer / more).
            s.mode == ChatMode.Split && s.splitTarget != null && !s.thinking -> {
                dispatch(ChatContract.Event.SplitContinued(text))
                viewModelScope.launch {
                    val session = currentState.aiSessionId
                    handleDecompose {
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
        dispatch(ChatContract.Event.TurnSubmitted(text))
        dispatch(ChatContract.Event.ThinkingStarted)
        viewModelScope.launch { handleDump(text) }
    }

    /**
     * 다시 작성/정리/쪼개기 — re-run the current mode's AI call. BD/AD/CV reset to awaiting input (the
     * re-send re-runs the AI); Split re-runs the decompose immediately with a "더 잘게" hint (or a fresh
     * start if there is no session yet).
     */
    private fun onRegenerate() {
        val s = currentState
        if (s.mode == ChatMode.Split && s.splitTarget != null) {
            dispatch(ChatContract.Event.Regenerated)
            viewModelScope.launch {
                val session = currentState.aiSessionId
                handleDecompose {
                    if (session != null) repository.continueDecompose(session, REGEN_SPLIT_MESSAGE)
                    else repository.startDecompose(currentState.splitTarget.orEmpty(), instruction = null)
                }
            }
        } else {
            dispatch(ChatContract.Event.Regenerated)
        }
    }

    private suspend fun handleDump(text: String) {
        when (val outcome = repository.dump(text)) {
            is ChatOutcome.Success -> {
                val r = outcome.value
                reveal(ChatMode.BrainDump) {
                    ChatContract.Event.AiCardsRevealed(
                        assistantText = r.assistantText.ifBlank { BD_RESULT_FALLBACK },
                        cards = r.tasks.toCards("bd"),
                        options = emptyList(),
                        sessionId = r.sessionId,
                    )
                }
            }
            is ChatOutcome.Failure -> failAi(ChatMode.BrainDump, outcome.status)
        }
    }

    private suspend fun handleSingleAdd(text: String) {
        when (val outcome = repository.singleAdd(text)) {
            is ChatOutcome.Success -> {
                val r = outcome.value
                reveal(ChatMode.QuickAdd) {
                    ChatContract.Event.AiCardsRevealed(
                        assistantText = r.assistantText.ifBlank { AD_RESULT_FALLBACK },
                        cards = r.task?.let { listOf(it).toCards("ad") } ?: emptyList(),
                        options = emptyList(),
                        sessionId = r.sessionId,
                    )
                }
            }
            is ChatOutcome.Failure -> failAi(ChatMode.QuickAdd, outcome.status)
        }
    }

    private suspend fun handleSuggest(text: String) {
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
            }
            is ChatOutcome.Failure -> failAi(ChatMode.WhatNow, outcome.status)
        }
    }

    private suspend fun handleDecompose(call: suspend () -> ChatOutcome<DecomposeResult>) {
        when (val outcome = call()) {
            is ChatOutcome.Success -> {
                val r = outcome.value
                // items == null → question turn (options only); items != null → decompose turn: the
                // separate firstStep is prepended to the steps so 담기 files it as the first subtask.
                val cards = r.items?.let { (listOfNotNull(r.firstStep) + it).toCards("sp") } ?: emptyList()
                reveal(ChatMode.Split) {
                    ChatContract.Event.AiCardsRevealed(
                        assistantText = r.assistantText.ifBlank { SP_RESULT_FALLBACK },
                        cards = cards,
                        options = r.options,
                        sessionId = r.sessionId,
                    )
                }
            }
            is ChatOutcome.Failure -> failAi(ChatMode.Split, outcome.status)
        }
    }

    /**
     * Apply a reveal event only if the launching [mode] is still active and the call is still in
     * flight ([ChatContract.State.thinking]) — a mode switch / reset during the await drops the stale
     * result.
     */
    private fun reveal(mode: ChatMode, event: () -> ChatContract.Event) {
        if (currentState.mode == mode && currentState.thinking) dispatch(event())
    }

    /** Drop the indicator and show the error snackbar — guarded like [reveal]. */
    private fun failAi(mode: ChatMode, status: HttpResponseStatus?) {
        if (currentState.mode != mode || !currentState.thinking) return
        dispatch(ChatContract.Event.AiFailed)
        setSideEffect(ChatContract.SideEffect.ShowMessage(status.toUserMessage()))
    }

    /** Map the AI drafts to presentation cards with stable per-turn ids (`"<prefix><index>"`). */
    private fun List<Task>.toCards(prefix: String): List<SuggestionCard> =
        mapIndexed { index, draft ->
            SuggestionCard(
                id = "$prefix$index",
                title = draft.title,
                memo = draft.memo,
                importance = draft.importance,
                estimateMinutes = draft.estimatedMinutes,
                order = index + 1,
            )
        }

    /** HTTP status (`null` = offline / transport failure) → user-facing snackbar copy (#120). */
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
        /** Analytics event for a 👍 on an AI message [#91] (≤40 chars, alnum+underscore, letter-first). */
        const val EVENT_THUMBS_UP = "chat_ai_thumbs_up"

        const val REPORT_SUCCESS_MESSAGE = "신고가 접수됐어요. 소중한 의견 감사합니다"
        const val REPORT_FAILURE_MESSAGE = "전송에 실패했어요. 잠시 후 다시 시도해주세요"

        /** Result-bubble fallbacks when the server returns a blank assistantText [#120]. */
        const val BD_RESULT_FALLBACK = "해야 할 일을 이렇게 정리해 봤어요."
        const val AD_RESULT_FALLBACK = "말씀하신 내용을 바탕으로 할 일을 정리했어요."
        const val SP_RESULT_FALLBACK = "아래와 같은 단계로 나눠봤어요."
        const val CV_REASON_FALLBACK = "지금 시작하기 좋은 일이에요."

        /** The "make it finer" hint sent when the user taps 다시 쪼개기 on a Split result. */
        const val REGEN_SPLIT_MESSAGE = "더 잘게 쪼개주세요"
    }
}
