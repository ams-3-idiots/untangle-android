package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.feature.chat.presentation.component.ChatCardDetailSheet
import com.untangle.feature.chat.presentation.component.ChatInputStrip
import com.untangle.feature.chat.presentation.component.ChatMessageItem
import com.untangle.feature.chat.presentation.component.ChatStepEditSheet

/**
 * Stateless AI-conversation screen (product spec v1 §4~7 · Figma 정본 [Chat] flows). The top is a
 * chat conversation, not a titled header: the greeting (avatar + bubble + inline mode chips) is the
 * leading turn of the append-only transcript ([ChatContract.State.messages] = frozen history + the
 * live segment, #9) — each mode's result confirmation card is nested in the transcript (QuickAdd
 * card / BrainDump rows / Split steps, with its 저장 CTA inside the card), and the shared input bar
 * sits below. There is no chrome above the conversation: no close (X) — the app-owned sheet is
 * dismissed by swipe/scrim — no 처음으로 되돌리기 button (#148: the floating reset was removed; a new
 * flow is started by picking a mode chip) and no pinned "쪼갤 항목" card (the Split target is conveyed
 * by the AI's question). The AI conversation is a **real backend** one (#120) — only the fixed
 * framing copy is client-owned static text; 저장/담기 persists real todos, and the Figma 정본 keeps the
 * conversation open after saving (in-conversation 저장했어요 + "더 필요한 일이 있으신가요?" + re-pick
 * chips), so there is no snackbar/dismiss on save. Stays `internal` (vertical slice).
 *
 * **Height & insets (#148).** The sheet takes [SHEET_HEIGHT_FRACTION] of the available height as
 * measured **once, when it opens** — a frozen value, deliberately not a live fraction. Two failure modes shaped this: filling the host's height covered the whole screen (the
 * overlay lost its "home is behind this" signal), while `fillMaxHeight(fraction)` re-measured on every
 * frame of the keyboard animation, which re-derived the sheet's drag anchors mid-gesture — the screen
 * shook and the sheet slipped straight to Hidden. A frozen height doesn't move with the keyboard, so neither does the anchor. Inside that box the transcript takes the remaining space via `weight(1f)`,
 * so the input strip and the AI disclosure sit on the sheet's bottom edge. The IME inset is owned in
 * **exactly one place** (the content [Column]'s `imePadding()`); the sheet-local snackbar in
 * `ChatSheet` no longer adds its own, because it is laid out inside the same keyboard-adjusted region.
 *
 * Screen-only composables (bubbles, mode chips, feedback row, result cards, picker, typing
 * indicator, CTA, input strip, edit sheets) live in the sibling `presentation/component/` package
 * (`internal`). Shared atoms come from core:designsystem; the input bar is core:ui's UntangleInputBar;
 * the transcript model/reducer lives in `ChatMessage.kt`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatScreen(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // [ChatContract.State.messages]는 파생 getter(history + activeSegment)라 **읽을 때마다** 리스트를
    // 새로 만든다 — 컴포지션당 한 번만 읽어 지역 변수로 쓴다(불필요한 재계산·재구성 비용 방지, #148).
    val messages = state.messages
    val imeVisible = WindowInsets.isImeVisible

    // 최신 대화를 계속 보이게 유지한다 (#148). 인사는 이제 `messages`의 첫 항목(history)이라
    // 메시지 i = LazyColumn 아이템 i다.
    //  (a) 새 턴(타이핑/결과)이 붙을 때.
    LaunchedEffect(messages.size) {
        listState.animateScrollToEnd(messages.size)
    }
    //  (b) 키보드가 **올라올** 때 — 보이는 영역이 줄어 마지막 턴이 가려지므로 다시 끌어내린다.
    //      내려갈 때는 스크롤하지 않는다: 위쪽 스크롤백을 읽다가 키보드를 닫았을 뿐인데 대화가
    //      맨 아래로 튀는 것은 사용자가 요청한 동작이 아니다(두 트리거를 한 effect에 묶으면
    //      `imeVisible`이 false로 바뀔 때도 함께 발화한다).
    LaunchedEffect(imeVisible) {
        if (imeVisible) listState.animateScrollToEnd(messages.size)
    }

    // 시트 높이 (#148 실기기 피드백) — **열릴 때 한 번 잰 가용 높이**의 [SHEET_HEIGHT_FRACTION].
    //
    // 두 가지를 동시에 만족해야 한다.
    //  (1) 화면을 다 덮으면 안 된다 — 위에 스크림이 남아야 "뒤에 홈이 있다"는 오버레이 신호가 산다.
    //  (2) 높이가 **지금** 남은 공간에 의존하면 안 된다 — `fillMaxHeight(fraction)`은 키보드
    //      애니메이션 매 프레임 기준값이 바뀌어 시트 높이를 다시 계산하게 만들고, 그때마다 시트의
    //      드래그 앵커가 재설정되며 화면이 떨리다 그대로 Hidden으로 미끄러졌다.
    // 그래서 비율은 유지하되 기준값을 **첫 컴포지션의 가용 높이로 얼린다**([remember]) — 챗은 항상
    // 키보드가 내려간 상태로 열리므로 이 값이 곧 "키보드 없는 전체 높이"다. 창 크기·상태바 인셋을
    // 직접 계산하는 방식은 시트가 자기 window를 갖는 탓에 값이 기대와 달라 폐기했다.
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val sheetHeight = remember { maxHeight * SHEET_HEIGHT_FRACTION }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .background(UntangleTheme.colors.background.gray)
                // 이 화면의 **유일한** IME 인셋 소유 지점 (#148 — ChatSheet 스낵바는 별도 적용 안 함).
                .imePadding(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    // 리스트 드래그가 시트를 닫아버리던 문제 (#148) — 아래 [rememberTranscriptDragGuard] 참조.
                    .nestedScroll(rememberTranscriptDragGuard(listState)),
                contentPadding = PaddingValues(
                    start = UntangleTheme.dimens.gutter,
                    end = UntangleTheme.dimens.gutter,
                    // 첫 AI 턴(탱글이 아바타)이 시트 핸들에 붙어 보이지 않도록 고정 여백 (#148).
                    // 스크롤로 위로 올라가는 것은 무관 — 시작 지점만 띄운다.
                    top = 20.dp,
                    bottom = 8.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // The greeting (Ai + mode chips) is the leading history turn (#9); the whole transcript
                // — history + the live segment — renders as one list.
                items(count = messages.size) { index ->
                    ChatMessageItem(message = messages[index], state = state, onIntent = onIntent)
                }
            }

            // C3 — AI 고지 캡션 (#91, Play·App Store 생성형 AI 정책 대응). 원래 상시 노출이었으나 사용자
            // 결정으로 **입력 중(키보드 노출)에만 숨긴다** (#148): 키보드가 올라오면 대화가 보일 공간이
            // 크게 줄어드는데 고지가 그 자리를 차지한다. 키보드를 내리면 즉시 복귀하므로 대화를 읽는
            // 모든 순간에는 고지가 함께 보인다. 저장 CTA와 0개 담기 재확인은 여기가 아니라 transcript
            // 안의 확정 카드에 있다(#100).
            if (!imeVisible) {
                Text(
                    text = "Untangle은 AI이며 실수할 수 있습니다",
                    style = UntangleTheme.typography.caption2,
                    color = UntangleTheme.colors.label.neutral,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = UntangleTheme.dimens.gutter, vertical = UntangleTheme.dimens.space1),
                )
            }

            ChatInputStrip(state = state, onIntent = onIntent)
        }
    }

    // Card edit sheet (§0.4 수정) — nested above the Chat overlay sheet (its own ModalBottomSheet
    // window). Split steps use the title-only [ChatStepEditSheet] (Figma 196:22139); BrainDump /
    // QuickAdd cards use the full [ChatCardDetailSheet] (title + memo + importance + estimate). Edits
    // push into state.cardDrafts and 저장 persists them.
    state.detailCardId?.let { id ->
        state.visibleCards.find { it.id == id }?.let { card ->
            val draft = state.effectiveDraft(card)
            val onUpdate: (CardDraft) -> Unit = { d ->
                onIntent(
                    ChatContract.Intent.UpdateCardDraft(
                        id = card.id,
                        title = d.title,
                        memo = d.memo,
                        importance = d.importance,
                        minutes = d.minutes,
                    ),
                )
            }
            val onDismiss = { onIntent(ChatContract.Intent.CloseCardDetail) }
            if (state.mode == ChatMode.Split) {
                ChatStepEditSheet(
                    parentTitle = state.splitTarget ?: "하위 단계",
                    card = card,
                    draft = draft,
                    onUpdate = onUpdate,
                    onDismiss = onDismiss,
                )
            } else {
                ChatCardDetailSheet(
                    card = card,
                    draft = draft,
                    onUpdate = onUpdate,
                    onDismiss = onDismiss,
                )
            }
        }
    }

    // Report modal (#91) — nested above the Chat overlay sheet (its own ModalBottomSheet window),
    // shown while an AI message's 👎 is active. The shared shell owns the type/detail draft; submit
    // and dismiss are routed back as intents (the sheet never closes itself). Title distinguishes it
    // from the settings feedback entry ("피드백 보내기").
    if (state.reportTargetId != null) {
        UntangleReportSheet(
            title = "응답 신고하기",
            typeOptions = REPORT_TYPE_OPTIONS,
            notice = REPORT_NOTICE,
            onSubmit = { typeIndex, detailText ->
                onIntent(ChatContract.Intent.SubmitReport(typeIndex, detailText))
            },
            onDismissRequest = { onIntent(ChatContract.Intent.DismissReport) },
        )
    }
}

/**
 * 시트가 차지하는 세로 비율 (#148) — 기준은 **열릴 때 한 번 잰** 가용 높이다. 나머지가 위쪽 스크림으로
 * 남아야 "뒤에 홈이 있다"는 오버레이 신호가 산다(화면 끝까지 닿으면 바텀시트를 쓰는 이유가 사라진다).
 */
private const val SHEET_HEIGHT_FRACTION = 0.9f

/**
 * 대화의 마지막 턴으로 스크롤한다 (#148).
 *
 * 목표 지점을 **마지막 아이템 자체**로만 잡는다. 한때 "콘텐츠 끝에서 clamp되도록" 아주 큰
 * `scrollOffset`을 함께 넘겼는데(마지막 항목이 짧은 마커일 때 그 위 답변이 밀려나는 것을 피하려고),
 * 실기기에서 **화면이 떨렸다** — 도달할 수 없는 지점을 향한 애니메이션이 사용자 스크롤과 맞물린 것으로
 * 보인다. 마지막 항목이 짧으면 리스트가 어차피 최대 스크롤에서 멈추므로 대부분의 경우 결과는 같다.
 */
private suspend fun LazyListState.animateScrollToEnd(messageCount: Int) {
    if (messageCount == 0) return
    animateScrollToItem(index = messageCount - 1)
}

/**
 * Transcript ↔ 시트 드래그 핸드오프 가드 (#148).
 *
 * `LazyColumn`은 자기가 스크롤할 수 없는 잔여 delta를 nested scroll로 부모(= 앱 소유
 * `ModalBottomSheet`)에 넘긴다. 그 기본 동작 때문에 **대화 중간에서 아래로 끌다가 리스트가 맨 위에
 * 닿는 순간 그대로 시트가 끌려 내려가 닫히고**, 리스트 끝(아래)에서는 잔여 delta에 시트가 미세하게
 * 반응했다 되돌아오는 떨림이 있었다. 그래서 리스트에 더 가까운 이 커넥션이 먼저 잔여 delta를 받아
 * 다음 규칙으로 소비 여부를 정한다(소비하면 시트까지 도달하지 않는다):
 *
 * - **제스처 시작 시점**에 리스트가 위로 더 스크롤될 수 있었다면(`canScrollBackward`) 그 제스처가
 *   끝날 때까지(플링 포함) 잔여 delta·속도를 **전부 소비**한다 → 대화 중간에서 끌어내려도 시트는
 *   움직이지 않는다.
 * - 제스처를 **리스트 최상단에서 새로 시작**했다면 아래 방향 잔여는 소비하지 않고 시트로 넘긴다 →
 *   "맨 위에서 한 번 더 당기면 닫힘"(사용자 확정 동작). 이때도 위 방향 잔여(리스트 끝)는 소비해
 *   떨림을 없앤다.
 *
 * 판정은 제스처당 한 번이며(`gestureActive`), 드래그 종료(`onPreFling`)에 해제해 다음 제스처가 새로
 * 판정되게 한다 — 플링을 새 터치로 끊어도 스냅샷이 남지 않는다. 플링 구간(`SideEffect` source)은
 * 같은 제스처의 연장이라 판정 결과를 그대로 쓴다.
 */
@Composable
private fun rememberTranscriptDragGuard(listState: LazyListState): NestedScrollConnection =
    remember(listState) {
        object : NestedScrollConnection {

            /**
             * 이번 제스처가 "리스트가 아직 위로 스크롤될 수 있던" 지점에서 시작됐는가 = 시트로 잔여를
             * 넘기지 않는다. `null` = 이번 제스처는 아직 판정 전.
             */
            private var startedScrollable: Boolean? = null

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // 판정은 **제스처의 첫 스크롤 이벤트**에서 한 번만 한다. 여기서 source 종류를 따지지
                // 않는 것이 의도다 — 드래그를 식별하는 상수(`UserInput`)가 런타임 값과 어긋나면
                // 판정이 통째로 건너뛰어져 `guarded`가 영영 false로 남고, 그러면 **모든** 제스처가
                // 시트로 넘어간다(= 리스트가 맨 위에 닿는 순간 시트가 닫히는 실패 모드). 뒤따르는
                // 플링(SideEffect)도 같은 제스처의 연장이라 판정을 이어받아야 하므로, 상수에 기대지
                // 않고 "판정 전이면 지금 판정한다"로 단순화한다.
                if (startedScrollable == null) {
                    startedScrollable = listState.canScrollBackward
                }
                // 리스트가 먼저 스크롤한다 — 여기서는 아무것도 소비하지 않는다.
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                // 시트로 잔여를 넘기는 유일한 경우: **최상단에서 새로 시작한** 제스처의 아래 방향
                // 잔여(= 맨 위에서 다시 당겨 닫기). 그때도 리스트가 정말 최상단인지 한 번 더 본다.
                val handOffToSheet = startedScrollable == false &&
                    available.y > 0f &&
                    !listState.canScrollBackward
                // 그 외(가드 제스처 전부 + 리스트 끝의 위쪽 잔여)는 삼켜서 시트가 반응하지 않게 한다.
                return if (handOffToSheet) Offset.Zero else available
            }

            /** 리스트 자체의 플링은 그대로 살린다(여기서 속도를 뺏지 않는다). */
            override suspend fun onPreFling(available: Velocity): Velocity = Velocity.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val guarded = startedScrollable != false
                // 제스처(드래그 + 이어지는 플링)가 여기서 끝난다 — 다음 제스처는 새로 판정한다.
                startedScrollable = null
                // 가드 제스처면 남은 속도까지 삼켜 시트가 플링으로 닫히지 않게 한다.
                return if (guarded) available else Velocity.Zero
            }
        }
    }

/**
 * Report-reason labels for the report modal (#91), re-aligned to the real 4-way server taxonomy
 * (#120), **index-aligned** with the declaration order of
 * [com.untangle.feature.chat.domain.model.ReportType]
 * (`INACCURATE, INCOMPLETE_RESPONSE, CONTENT_REPORT, OTHER`): the picked index round-trips through
 * `ReportType.entries[typeIndex]` in [ChatViewModel]. Keep the two in lock-step.
 */
internal val REPORT_TYPE_OPTIONS: List<String> = listOf(
    "부정확", // INACCURATE
    "불완전한 응답", // INCOMPLETE_RESPONSE
    "콘텐츠 신고", // CONTENT_REPORT
    "기타", // OTHER
)

/** The report modal's data-transfer notice (#91) — shown above the submit button. */
private const val REPORT_NOTICE =
    "제출 시 신고 내용과 이 대화 내용이 Untangle 서버로 전송되어 서비스 개선과 안전을 위해 검토됩니다."
