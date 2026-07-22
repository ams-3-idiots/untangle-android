package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.model.Importance
import com.untangle.core.navigation.ChatStartMode
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.OnboardingProgress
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
import javax.inject.Inject

/** SavedStateHandle key for the frozen transcript scrollback (#9 — process-death survival). */
private const val KEY_HISTORY = "chat_history"

/**
 * SavedStateHandle key marking an onboarding-chat run (#131) — written by `Enter(onboarding = true)`
 * so a process-death VM recreation can re-run the onboarding stage query (the sheet's once-per-open
 * guard survives the death and won't re-fire Enter).
 */
private const val KEY_ONBOARDING = "chat.onboarding"

/**
 * SavedStateHandle key for the AI turn sequence (#131 후속). Persisted next to [KEY_HISTORY] so a
 * process-death recreation keeps issuing **fresh** result ids: the restored scrollback still holds
 * the pre-death `"bd_result#n"` bubbles, and restarting the counter at 0 would let a new turn reuse
 * one of those ids (a report would then flag two lines as the target).
 */
private const val KEY_TURN_SEQ = "chat.turn_seq"

/**
 * Restore the frozen transcript scrollback from [SavedStateHandle] on VM (re)creation (#9). On a
 * fresh open this is empty → seed the greeting so the screen never renders blank; on process-death
 * recreation it decodes the persisted [ChatMessage] history (best-effort — a decode failure falls
 * back to the greeting). The live segment (in-progress mode) is intentionally not persisted, so a
 * process death keeps the scrollback but resets any in-progress turn.
 *
 * 온보딩 세션(#131)은 JSON 복원을 **하지 않는다** — transcript는 항상 stage 재조회
 * ([ChatContract.Event.OnboardingStarted], init의 재진입 경로)로 재구성한다(단일 경로); 조회가
 * 도착할 때까지의 자리는 온보딩 인사 시드다.
 */
private fun restoreInitialHistory(handle: SavedStateHandle): List<ChatMessage> {
    if (handle.get<Boolean>(KEY_ONBOARDING) == true) return onboardingGreetingHistory()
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
    ChatContract.State(
        history = restoreInitialHistory(savedStateHandle),
        turnSeq = savedStateHandle.get<Int>(KEY_TURN_SEQ) ?: 0,
    ),
) {

    init {
        // Persist the frozen scrollback so it survives process death (#9). Only history matters —
        // the live segment is derived and intentionally not restored.
        viewModelScope.launch {
            uiState.map { it.history }.distinctUntilChanged().collect { history ->
                savedStateHandle[KEY_HISTORY] = Json.encodeToString(history)
            }
        }

        // 턴 시퀀스도 함께 저장 (#131 후속) — 복원된 스크롤백의 결과 id와 겹치지 않게 이어서 발급한다.
        viewModelScope.launch {
            uiState.map { it.turnSeq }.distinctUntilChanged().collect { turnSeq ->
                savedStateHandle[KEY_TURN_SEQ] = turnSeq
            }
        }

        // 사용자 이름은 datastore가 SSOT (#129 인사말 개인화): Flow 관찰만으로 상태에 반영한다 —
        // 인사 버블은 렌더 시점에 이 값으로 카피만 치환한다(히스토리 시드 불변, greetingText 참조).
        viewModelScope.launch {
            repository.observeUserName().collect { name ->
                dispatch(ChatContract.Event.UserNameChanged(name))
            }
        }

        // 온보딩 재구성 (#131): 프로세스 데스 후 VM 재생성 시 ChatSheet의 rememberSaveable 가드가
        // Enter를 재발화하지 않으므로, 기록된 플래그로 stage(onboardingProgress)를 재조회해 동일
        // 경로로 재구성한다 — transcript JSON 복원 대신 항상 stage 재조회 단일 경로
        // (restoreInitialHistory도 온보딩이면 JSON을 읽지 않는다).
        if (savedStateHandle.get<Boolean>(KEY_ONBOARDING) == true) {
            enterOnboarding()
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

            ChatContract.Intent.GoHome ->
                setSideEffect(ChatContract.SideEffect.NavigateHome)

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
            // 재방문 진입 판정 결과 (#148) — 진입 직후와 저장/스킵 직후가 같은 이벤트로 들어온다.
            // 현재 세그먼트를 얼리고 상황 안내([entryTurns])를 붙인 뒤 그 상황의 모드로 갈아탄다:
            // 0개 = 곧바로 쏟아내기, 3개 이상+미완료 = 쪼개기 대상 선택, 나머지 = 칩 선택 대기(None).
            // 다른 fresh-State 분기와 같은 스냅샷 규율(turnSeq·피드백 세트·userName·onboarding 승계).
            is ChatContract.Event.EntryResolved ->
                ChatContract.State(
                    history = state.freeze() + entryTurns(event.entry),
                    entry = event.entry,
                    pickLimit = event.pickLimit,
                    pickTargets = event.candidates,
                    mode = when (event.entry) {
                        ChatEntry.FreshStart -> ChatMode.BrainDump
                        ChatEntry.SplitOnly -> ChatMode.Split
                        else -> ChatMode.None
                    },
                    chipEntered = false,
                    turnSeq = state.turnSeq,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )

            // A mode chip freezes the current segment into history and starts a fresh segment for the
            // picked mode with the chip-entry echo shown (chipEntered = true). The feedback sets
            // (👍 thumbsUpIds + 신고 완료 reportedIds, #134), the turn sequence (#131 후속), the
            // userName snapshot (#129) AND the onboarding flag (#131) persist across the switch —
            // every fresh-State construction below carries them so a segment restart can never
            // silently drop the loaded name / the onboarding run / the turn counter (a reset counter
            // would re-issue result ids) or un-mark feedback the user already gave on frozen turns.
            // 모드 전환 자체는 AI 턴이 아니므로 +1 하지 않는다 — 이어지는 send가 올린다.
            //
            // #148 진입 스냅샷(entry·pickLimit·pickTargets)도 같은 규율로 승계한다. 특히
            // [pickTargets]: 재방문 2칩에서 [쪼개기]를 고르면 이 분기를 지나 Split로 들어오는데,
            // 후보를 여기서 날리면 정작 대상 선택 카드가 빈 채로 열린다.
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

            // A context-entered Split (from a todo's 쪼개기) freezes the current segment, mounts the
            // target and starts thinking (the decompose call fires from onEnter) — no chip echo.
            // #131 후속: split-pick 확정([세분화하기])만 echoTitle = true로 들어와 고른 할 일 제목을
            // 유저 말풍선으로 남긴다 — 그래야 "골랐다"는 사실이 대화에 보인다. todo 화면발 컨텍스트
            // 진입(itemId)은 대화 턴이 아니므로 echo 없음(기존 동작 불변).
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
                    // decompose 호출이 곧바로 뜬다 = 새 AI 턴 (#131 후속).
                    turnSeq = state.turnSeq + 1,
                    entry = state.entry,
                    pickLimit = state.pickLimit,
                    pickTargets = state.pickTargets,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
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
                    // decompose 호출이 곧바로 뜬다 = 새 AI 턴 (#131 후속).
                    turnSeq = state.turnSeq + 1,
                    entry = state.entry,
                    pickLimit = state.pickLimit,
                    pickTargets = state.pickTargets,
                    thumbsUpIds = state.thumbsUpIds,
                    reportedIds = state.reportedIds,
                    userName = state.userName,
                    onboarding = state.onboarding,
                )

            // From idle OR after a save, a typed turn freezes the current segment and starts a fresh
            // brain dump (§4 · 더 필요한 일 → 새 대화).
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

                // 같은 모드 세션의 **두 번째 이후** 턴 (#131 후속): 직전 교환(유저 입력 + AI 답변)을
                // 히스토리로 얼려 위에 남기고 새 턴을 그 아래에 잇는다. 예전에는 userText를 덮어썼고
                // 이어지는 ThinkingStarted가 assistantText·resultCards를 지워 직전 교환이 통째로
                // 사라졌다(AI가 할 일을 못 뽑아 재입력을 안내한 경로에서 실측). fresh-State라 직전
                // 결과 잔재(카드·체크·픽·옵션·추천)는 기본값으로 함께 클리어된다.
                // chipEntered = false · introShown = true 로 세그먼트 프리앰블(칩 echo + 모드 전환
                // 라벨 · 모드 인트로)이 두 번 그려지는 것을 막는다 — 그 턴들은 방금 얼린 히스토리에
                // 이미 있다. aiSessionId는 이어받지 않는다(BD/AD/CV는 매 턴 새 호출 — Regenerated와
                // 동일한 형상).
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

                // 모드 진입 후 첫 입력: 현재 세그먼트의 턴을 채우기만 한다(새 AI 턴이므로 시퀀스는 +1).
                else -> state.copy(userText = event.text, turnSeq = state.turnSeq + 1)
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
                    // 새 decompose 턴 (#131 후속) — 직전 sp_turn의 👍/신고 대상과 분리된다.
                    turnSeq = state.turnSeq + 1,
                    // 직전 턴의 카드 편집 상태 정리 (#131 후속): 카드 id가 턴 스코프라 stale draft는
                    // 이미 매칭되지 않지만, 맵에 남겨두면 세션 내내 쌓이기만 한다. 열려 있던 편집 시트도
                    // 그 카드가 사라지므로 함께 닫는다(Committed 분기와 동일 처리).
                    cardDrafts = emptyMap(),
                    detailCardId = null,
                )

            // BD 픽 토글 (#131): 기본 미체크·최대 [ChatContract.State.pickLimit]개(#148 — 오늘 이미
            // 배정된 만큼 자리가 준다). 상한을 넘는 체크 시도는 상태를 바꾸지 않고 pickLimitHit만
            // 세워 카드 내 캡션으로 안내한다; 성공 토글(체크/해제)은 캡션을 지운다.
            is ChatContract.Event.CardToggled -> when {
                event.id in state.checkedCardIds ->
                    state.copy(checkedCardIds = state.checkedCardIds - event.id, pickLimitHit = false)
                state.checkedCardIds.size >= state.pickLimit ->
                    state.copy(pickLimitHit = true)
                else ->
                    state.copy(checkedCardIds = state.checkedCardIds + event.id, pickLimitHit = false)
            }

            // 온보딩 stage 재구성 (#131) — 진입/리셋/프로세스 데스 공용 단일 경로. userName
            // 스냅샷만 유지하고 나머지는 stage가 정의하는 초기 상태로 재구성한다. turnSeq는 0으로
            // 리셋(#131 후속): 대화를 처음부터 다시 세우고 피드백 세트(👍/신고 완료)도 함께 비우므로
            // 재사용될 id에 딸린 유령 표시가 없다.
            is ChatContract.Event.OnboardingStarted -> when (val progress = event.progress) {
                OnboardingProgress.NotStarted ->
                    ChatContract.State(
                        history = onboardingGreetingHistory(),
                        mode = ChatMode.BrainDump,
                        chipEntered = false,
                        onboarding = true,
                        userName = state.userName,
                    )
                is OnboardingProgress.TasksSaved ->
                    // 쪼개기 질문 단계로 직행: committed 턴들은 history 시드에, SplitPick 마커는
                    // activeSegment(resumed 분기)가 라이브로 렌더한다. 유저 echo 없음.
                    ChatContract.State(
                        history = onboardingResumeHistory(progress.saved),
                        mode = ChatMode.BrainDump,
                        chipEntered = false,
                        onboarding = true,
                        committed = true,
                        savedTasks = progress.saved,
                        // 재개 지점의 선택 카드가 렌더하는 후보 (#148 — 카드는 pickTargets를 읽는다).
                        pickTargets = progress.saved,
                        savedCount = progress.saved.size,
                        userName = state.userName,
                    )
            }

            // Split-pick 단일 선택 (#131): 같은 행 재탭 = 해제, 다른 행 = 교체.
            is ChatContract.Event.SplitPickToggled ->
                state.copy(splitPickId = if (state.splitPickId == event.id) null else event.id)

            // [아직 없어] (#131, 일반 챗 전용): committed 세그먼트를 얼리고 decline echo까지만
            // 남긴다 (SplitPick 마커는 freeze가 떨군다). 다음 안내는 곧이어 오는 재판정
            // ([ChatContract.Event.EntryResolved], #148)이 붙인다 — 예전의 "더 필요한 일" + 4모드
            // 칩은 진입점 은퇴와 함께 제거됐다.
            ChatContract.Event.SplitSkipped ->
                ChatContract.State(
                    history = state.freeze() + ChatMessage.User(SPLIT_SKIP_LABEL),
                    mode = ChatMode.None,
                    // AI 턴이 아니므로 +1 없이 승계만 (#131 후속) — 리셋하면 다음 모드가 id를 재사용한다.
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

            // 신고가 서버에 접수됐다 (#134) — 그 메시지의 👎를 완료(검정 bold)로 표시한다. 실패한
            // 제출은 이 이벤트를 내지 않으므로 행은 그대로 남아 재시도할 수 있다.
            is ChatContract.Event.ReportSubmitted ->
                state.copy(reportedIds = state.reportedIds + event.id)

            // 처음으로 — full reset back to the idle greeting (history = greeting only, 피드백 세트
            // [👍/신고 완료] cleared). The userName snapshot survives (#129) — onEnter dispatches this
            // every open, and dropping it would momentarily de-personalize the greeting until the
            // flow re-emits. turnSeq도 0으로 리셋(#131 후속): 대화를 처음부터 세우고 피드백 세트를
            // 함께 비우므로 재사용될 결과 id에 딸린 유령 👍/신고 완료 표시가 없다.
            ChatContract.Event.FlowReset ->
                ChatContract.State(
                    history = greetingHistory(),
                    userName = state.userName,
                )

            // 다시 작성/정리/쪼개기 — freeze the current result into history and re-run the mode below it.
            // BD/AD/CV reset to awaiting input (the re-send re-runs the AI); Split re-runs the decompose
            // immediately (thinking = true; onRegenerate fires the continue call). 두 분기 모두 새 AI
            // 턴이라 turnSeq +1 (#131 후속) — BD/AD/CV는 뒤따르는 TurnSubmitted가 한 번 더 올리지만
            // 시퀀스는 단조 증가 카운터일 뿐이라 값이 건너뛰어도 무방하다.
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
                    // #131: 새 턴은 픽 상태를 이어받지 않는다 — 이전 턴의 체크/선택이 새 결과에
                    // 유령처럼 남지 않게 전부 클리어(#131 후속으로 카드 id가 턴 스코프가 됐지만,
                    // 상태를 명시적으로 비우는 쪽이 읽는 사람에게 분명하다).
                    checkedCardIds = emptySet(),
                    pickLimitHit = false,
                    splitPickId = null,
                    savedTasks = emptyList(),
                    // 카드 편집값·열린 편집 시트도 턴과 함께 정리 (#131 후속) — 턴 스코프 id라 stale
                    // draft가 새 카드에 매칭되진 않지만 맵이 계속 쌓이는 것을 막는다.
                    cardDrafts = emptyMap(),
                    detailCardId = null,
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
                    savedTasks = event.savedTasks,
                    // 방금 저장한 항목이 곧바로 쪼개기 후보가 된다 (#148 — 선택 카드가 읽는 자리).
                    // BD가 아닌 모드는 빈 리스트라 옛 후보(진입 시점의 오늘 할 일)도 함께 비워진다:
                    // 저장으로 상황이 바뀌었으니 후보는 재판정이 다시 채우는 게 맞다.
                    pickTargets = event.savedTasks,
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
     *
     * [onboarding] = true (#131) routes to [enterOnboarding] instead: no [ChatContract.Event
     * .FlowReset] — the transcript is rebuilt from the persisted stage
     * ([ChatRepository.onboardingProgress]), the single reconstruction path.
     *
     * [startMode] (#141) = Revisit이 [오늘 할 일 정하기]로 연 진입: 리셋 직후 그 모드의
     * [ChatContract.Event.ModeSelected]를 **모드 칩 탭과 똑같이** 태워, 인사 화면 대신 해당
     * 플로우로 바로 시작한다(칩 echo + "✨ 모드 전환" 라벨 + 인트로 = 칩 진입과 구별 불가).
     * 우선순위: `onboarding`(stage 재조회 단일 경로 — #131 계약 보존) > `itemId`(쪼개기 컨텍스트
     * 진입) > `startMode`. 앞의 둘이 있으면 [startMode]는 무시된다 — 셋은 서로 다른 진입 계약이라
     * 겹쳐 실행하면 세그먼트가 두 벌로 갈라진다.
     *
     * 그 셋 중 어느 것도 아닌 **평범한 재방문**은 [resolveEntry]가 오늘 배정 개수를 읽어 대화를
     * 정한다 (#148) — 4모드 칩 picker는 은퇴했으므로 이 경로 없이는 인사만 남는다.
     *
     * 프로세스 데스 복원은 칩 진입과 **동일 규칙**이다: 진입 사실을 따로 기억하지 않으므로
     * (온보딩만 [KEY_ONBOARDING] 플래그를 둔다) 스크롤백만 복원되고 진행 중이던 턴은 리셋된다 —
     * 칩으로 들어간 세션과 형상이 같다.
     */
    private fun onEnter(itemId: String?, onboarding: Boolean, startMode: ChatStartMode?) {
        if (onboarding) {
            enterOnboarding()
            return
        }
        // 일반 진입: 이전 온보딩 플래그가 남아 있으면 지운다 — 이후 프로세스 데스 복원이 온보딩
        // 경로(stage 재조회)로 새지 않게 (#131).
        savedStateHandle[KEY_ONBOARDING] = false
        dispatch(ChatContract.Event.FlowReset)
        if (itemId != null) {
            viewModelScope.launch {
                val title = repository.getSplitTargetTitle(itemId) ?: "이 할 일"
                dispatch(ChatContract.Event.ContextEntered(itemId, title))
                handleDecompose { repository.startDecompose(title, instruction = null) }
            }
            return
        }
        viewModelScope.launch { resolveEntry(startMode) }
    }

    /**
     * 오늘 배정 개수로 진입/다음 단계를 정한다 (#148) — 진입 직후와 저장/스킵 직후가 **이 한 함수**를
     * 공유한다(그래서 "다시 열었을 때"와 "한 단계 끝냈을 때"의 안내가 갈라지지 않는다).
     *
     * [startMode]가 있으면(Revisit의 BD 직행, #141) 판정을 [ChatEntry.Standard]로 눌러 그 진입
     * 계약을 지키되 [pickLimit]만 오늘 기준으로 반영한 뒤, 기존대로 칩 탭과 똑같은
     * [ChatContract.Event.ModeSelected]를 태운다 — 이미 오늘 2개를 정해 뒀다면 쏟아내기에서도 1개만
     * 고를 수 있어야 "오늘 3개"가 같은 뜻을 유지한다.
     *
     * 후보(오늘의 미완료 할 일)는 분기와 무관하게 그대로 실어 보낸다: 쪼개기 대상 선택 카드가 읽는
     * 유일한 자리이고, 카드가 뜨지 않는 분기에선 아무도 읽지 않는다.
     */
    private suspend fun resolveEntry(startMode: ChatStartMode? = null) {
        val snapshot = repository.homeSnapshot()
        dispatch(
            ChatContract.Event.EntryResolved(
                entry = if (startMode != null) ChatEntry.Standard else snapshot.toChatEntry(),
                candidates = snapshot.activeTasks,
                pickLimit = snapshot.pickLimit(),
            ),
        )
        // 칩 탭이 만드는 것과 정확히 같은 이벤트 (#141) — `Intent.SelectMode` 라우팅과 동일.
        startMode?.let { dispatch(ChatContract.Event.ModeSelected(it.toChatMode())) }
    }

    /**
     * 중립 진입 키([ChatStartMode], core:navigation) → 이 슬라이스의 모드 (#141). 모드 enum은
     * `internal`이라 밖으로 내보낼 수 없으므로 번역은 여기서 끝난다. 명시 `when`이라 진입 키가
     * 늘면 컴파일 에러로 드러난다(조용한 누락 금지).
     */
    private fun ChatStartMode.toChatMode(): ChatMode = when (this) {
        ChatStartMode.BRAIN_DUMP -> ChatMode.BrainDump
    }

    /**
     * 온보딩 진입/재구성 (#131) — fresh open, reset and process-death recreation all run this one
     * path: flag the run in [SavedStateHandle], then re-query the
     * persisted stage and rebuild the transcript from it ([ChatContract.Event.OnboardingStarted]).
     * No transcript restore, ever — the stage (prefs ids + Room rows) is the SSOT.
     */
    private fun enterOnboarding() {
        savedStateHandle[KEY_ONBOARDING] = true
        viewModelScope.launch {
            val progress = repository.onboardingProgress()
            dispatch(ChatContract.Event.OnboardingStarted(progress))
        }
    }

    /**
     * Split-pick [세분화하기] (#131): mount the selected just-saved todo as the Split context
     * target and start the decompose. **No [ChatRepository.addSplitTarget]** — the task is already
     * in Room (it was just committed); re-adding would store a duplicate. [ChatContract.Event
     * .ContextEntered] carries `splitTargetId = pick.id`, so the committed steps file under it —
     * the whole existing Split flow (schedule question → step list → 저장) is reused as-is.
     *
     * `echoTitle = true` (#131 후속): 고른 할 일 제목을 유저 말풍선으로 남긴다 — 카드에서 고르고
     * 버튼을 눌렀는데 대화에 아무 흔적이 없어 "반응이 없다"고 읽히던 문제(디자인 정본 418:22293도
     * 카드 아래 유저 말풍선을 보여준다).
     */
    private fun onConfirmSplitPick() {
        val s = currentState
        // 후보는 [ChatContract.State.pickTargets] 한 자리에서 온다 (#148) — BD 저장 직후엔 방금
        // 저장한 항목, 재방문 진입에선 오늘의 미완료 할 일.
        val pick = s.pickTargets.find { it.id == s.splitPickId } ?: return
        dispatch(ChatContract.Event.ContextEntered(pick.id, pick.title, echoTitle = true))
        viewModelScope.launch {
            handleDecompose { repository.startDecompose(pick.title, instruction = null) }
        }
    }

    /**
     * Split-pick [아직 없어] (#131): non-onboarding only — the onboarding flow requires one split,
     * so the button isn't rendered there and a stray intent is dropped by the guard.
     *
     * 스킵도 "한 단계를 끝낸 것"이라 곧바로 개수를 다시 판정해 다음 안내를 붙인다 (#148 —
     * [resolveEntry], 저장 후와 같은 경로). 그래서 스킵 이벤트 자체는 decline echo까지만 남긴다.
     */
    private fun onDeclineSplit() {
        if (currentState.onboarding) return
        dispatch(ChatContract.Event.SplitSkipped)
        viewModelScope.launch { resolveEntry() }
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
     * The correlation id sent as `sessionId` is the **server AI session**
     * ([ChatContract.State.aiSessionId], #120): the backend looks it up and answers `404 ai session
     * not found` for anything else, so the client-generated per-open uuid this used to send (#91,
     * written before the real backend existed) made **every** report fail. Null when no AI turn has
     * happened yet — the settings feedback path sends null too, and the server accepts it (#134).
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
     * 저장/담기 [#84] — persist the result cards as real todos, then continue in-conversation (Figma
     * 정본: no dismiss/snackbar [#100]). BrainDump/QuickAdd commit top-level tasks; WhatNow commits its
     * single recommended pick as a top-level task (§8c); Split commits subtasks under
     * [ChatContract.State.splitTargetId] (list order = run order). For card modes the committed values
     * come from each checked card's detail draft (§0.4 수정) seeded with the AI card's own values,
     * **plus the card's carry-through server metadata** (due/reminder/sourceExcerpt — no edit surface,
     * so it is read off the card itself, #157); WhatNow uses the recommendation directly (its wire type
     * carries no such metadata). The write runs in [viewModelScope]; only after it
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
                        // WhatNow의 `nowTask`(#120)는 제목·이유·첫 걸음만 주는 다른 wire 타입이라
                        // 실어 올 서버 메타데이터가 없다 (#157 스코프 제외).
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
                    // 두 출처를 합친다 (#157): 사용자가 고친 값은 draft에서, AI가 채운 메타데이터는
                    // 카드 원본에서 — 후자는 편집 표면이 없으므로 draft에 존재하지 않는다.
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
        // Post-save copy: QuickAdd/WhatNow echo the saved title; Split names the parent; BrainDump the count.
        val savedTitle = when (s.mode) {
            ChatMode.QuickAdd -> items.firstOrNull()?.title
            ChatMode.Split -> s.splitTarget
            ChatMode.WhatNow -> items.firstOrNull()?.title
            else -> null
        }
        val mode = s.mode
        val onboarding = s.onboarding
        viewModelScope.launch {
            val saved = repository.commit(items, parentId, raw)
            // 온보딩 progress 기록 (#131) — best-effort: prefs 기록 실패가 방금 성공한 Room 저장의
            // 대화 지속(Committed)을 막아선 안 된다 (최악은 재진입 시 stage 미복원 = 처음부터).
            if (onboarding) {
                when (mode) {
                    ChatMode.BrainDump ->
                        runCatching { repository.markOnboardingTasksSaved(saved.map { it.id }) }
                    ChatMode.Split ->
                        runCatching { repository.setOnboardingChatDone() }
                    else -> Unit
                }
            }
            dispatch(
                ChatContract.Event.Committed(
                    count = items.size,
                    title = savedTitle,
                    // BD만 저장 결과를 실어 split-pick 후보로 쓴다 (#131) — 타 모드는 기존 상태 유지.
                    savedTasks = if (mode == ChatMode.BrainDump) saved else emptyList(),
                ),
            )
            // 쪼개기 저장으로 한 단계가 끝났다 (#148) — 개수를 다시 판정해 다음 상황을 안내한다
            // (BD 저장은 그대로 쪼개기 질문으로 이어지므로 여기서 재판정하지 않는다). 온보딩은
            // 완주 CTA로 종결되는 자기 계약이 있어 제외.
            if (!onboarding && mode == ChatMode.Split) resolveEntry()
        }
    }

    /**
     * Input-bar send / option-chip tap. From the idle picker / a BD·AD·CV awaiting-or-failed state this
     * starts (or retries) the turn; for a chip-entered Split with no target yet it persists the typed
     * task-to-split (write-first, #117) then starts the decompose; while a Split conversation is open
     * it continues the decompose (a picked option or a typed answer). Inert while a call is in flight
     * ([thinking]) or a result is already shown (use 다시 작성하기).
     *
     * 입력바가 닫힌 상황(#148 — 오늘을 다 끝냈거나 위 카드에서 대상을 골라야 하는 단계)에서는
     * 아무것도 하지 않는다. UI가 이미 `enabled = false`로 막지만, 상태 판단은 한 곳에서 끝내는 게
     * 맞고 옵션 칩 같은 다른 경로가 같은 인텐트를 태울 수 있다.
     */
    private fun onSend(text: String) {
        val s = currentState
        if (!s.inputEnabled) return
        when {
            // 온보딩 쪼개기 질문 단계 (#131): 자유 입력으로 새 BD를 시작하지 않는다 — 선택 카드로만
            // 진행(placeholder가 안내). 일반 챗의 같은 단계는 아래 committed 분기로 새 BD 허용.
            s.onboarding && s.committed && s.mode == ChatMode.BrainDump && s.savedTasks.isNotEmpty() -> Unit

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
        when {
            s.mode == ChatMode.Split && s.splitTarget != null -> {
                dispatch(ChatContract.Event.Regenerated)
                viewModelScope.launch {
                    val session = currentState.aiSessionId
                    handleDecompose {
                        if (session != null) repository.continueDecompose(session, REGEN_SPLIT_MESSAGE)
                        else repository.startDecompose(currentState.splitTarget.orEmpty(), instruction = null)
                    }
                }
            }

            // BD 다시 정리하기 (#131): 마지막 dump 텍스트를 캡처해 아래 세그먼트에서 자동 재실행 —
            // 재타이핑 불필요. Regenerated가 세그먼트를 얼리고 나면 startBrainDump가 같은 텍스트로
            // TurnSubmitted(mid-flow copy) → ThinkingStarted → dump를 다시 태운다.
            s.mode == ChatMode.BrainDump && s.userText != null -> {
                val text = s.userText
                dispatch(ChatContract.Event.Regenerated)
                startBrainDump(text)
            }

            else -> dispatch(ChatContract.Event.Regenerated)
        }
    }

    private suspend fun handleDump(text: String) {
        when (val outcome = repository.dump(text)) {
            is ChatOutcome.Success -> {
                val r = outcome.value
                reveal(ChatMode.BrainDump) {
                    ChatContract.Event.AiCardsRevealed(
                        assistantText = r.assistantText.ifBlank { BD_RESULT_FALLBACK },
                        cards = r.tasks.toCards("bd", currentState.turnSeq),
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
                        cards = r.task?.let { listOf(it).toCards("ad", currentState.turnSeq) } ?: emptyList(),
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
                val cards = r.items
                    ?.let { (listOfNotNull(r.firstStep) + it).toCards("sp", currentState.turnSeq) }
                    ?: emptyList()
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

    /**
     * Map the AI drafts to presentation cards with **턴 스코프** ids (`"<prefix><index>#<turnSeq>"`,
     * #131 후속 — [cardId]). [turnSeq] is always read as `currentState.turnSeq` at the call site: every
     * AI call is launched **after** its turn-starting event (`TurnSubmitted`/`ContextEntered`/
     * `SplitTargetCreated`/`SplitContinued`/`Regenerated`) already dispatched the `+1`, and nothing
     * suspends between reading it and the reveal — so it is exactly the turn these cards belong to
     * (the same value [activeSegment] uses for the result bubble id).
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
                // 서버 메타데이터는 편집 대상이 아니라 carry-through다 (#157) — 카드에 실어 두었다가
                // [onCommit]이 draft 편집값과 합쳐 저장한다.
                dueDate = draft.dueDate,
                dueTime = draft.dueTime,
                reminderMinutesBefore = draft.reminderMinutesBefore,
                sourceExcerpt = draft.sourceExcerpt,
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

        /** The "make it finer" hint sent when the user taps 더 쪼개기 on a Split result. */
        const val REGEN_SPLIT_MESSAGE = "더 잘게 쪼개주세요"
    }
}
