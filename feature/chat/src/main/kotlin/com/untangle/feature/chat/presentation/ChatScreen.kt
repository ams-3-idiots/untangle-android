package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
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
 * **Height & insets (#148).** The screen fills the height the host sheet gives it (no screen-ratio
 * height): the transcript takes the remaining space via `weight(1f)`, so the input strip and the AI
 * disclosure always sit on the bottom edge of the sheet — a fixed 94% of the *screen* used to fight
 * the sheet's own resize when the keyboard opened and pushed the strip out of view. The IME inset is
 * owned in **exactly one place** (the content [Column]'s `imePadding()`); the sheet-local snackbar in
 * `ChatSheet` no longer adds its own, because it is laid out inside the same keyboard-adjusted
 * region. (In the current host that padding resolves to 0: M3's `ModalBottomSheet` already applies —
 * and thereby consumes — `imePadding()` on its container, so the whole sheet rides the keyboard.
 * Keeping it here means the screen stays correct if it is ever hosted somewhere that doesn't.)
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

    Column(
        modifier = modifier
            .fillMaxWidth()
            // 시트가 화면을 **전부** 덮지 않도록 가용 높이의 일부만 차지한다 (#148 실기기 피드백).
            // 화면 절대값이 아니라 **시트가 준 가용 높이의 비율**이라, 키보드가 올라와 영역이 줄면
            // 여백도 함께 줄어든다(위쪽 스크림이 항상 조금 보인다 = 이 화면이 오버레이라는 신호).
            .fillMaxHeight(SHEET_HEIGHT_FRACTION)
            .background(UntangleTheme.colors.background.gray)
            // 이 화면의 **유일한** IME 인셋 소유 지점 (#148 — ChatSheet의 스낵바는 별도 적용하지 않는다).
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
 * 시트가 차지하는 세로 비율 (#148). 100%면 오버레이가 화면을 통째로 덮어 "뒤에 홈이 있다"는 신호가
 * 사라진다 — 실기기에서 그렇게 보였다. 가용 높이 기준이라 키보드가 올라와도 비율은 유지된다.
 */
private const val SHEET_HEIGHT_FRACTION = 0.94f

/**
 * 대화의 **끝**으로 스크롤한다 (#148 실기기 피드백).
 *
 * `animateScrollToItem(lastIndex)`는 마지막 **아이템의 위쪽**을 뷰포트 상단에 맞춘다. 마지막 항목이
 * 짧은 마커(피드백 행·칩)일 때는 그 위에 있던 AI 답변이 화면 밖으로 밀려나 "탱글이 말이 잘려서 다시
 * 올려야" 했다. 큰 [scrollOffset]을 함께 넘기면 스크롤 위치가 콘텐츠 끝에서 clamp되므로, 아이템
 * 높이를 모르고도 **항상 마지막 픽셀까지** 내려간다.
 */
private suspend fun LazyListState.animateScrollToEnd(messageCount: Int) {
    if (messageCount == 0) return
    animateScrollToItem(index = messageCount - 1, scrollOffset = SCROLL_TO_END_OFFSET)
}

/** 콘텐츠 끝에서 clamp되도록 넉넉히 잡은 스크롤 오프셋(px) — [animateScrollToEnd] 참조. */
private const val SCROLL_TO_END_OFFSET = 100_000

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

            /** 이번 제스처가 "리스트 중간"에서 시작됐다 = 시트로 잔여를 넘기지 않는다. */
            private var guarded = false

            /** 현재 제스처의 판정이 끝났는지 — 드래그 시작 프레임에만 [guarded]를 새로 정한다. */
            private var gestureActive = false

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && !gestureActive) {
                    gestureActive = true
                    guarded = listState.canScrollBackward
                }
                // 리스트가 먼저 스크롤한다 — 여기서는 아무것도 소비하지 않는다.
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset =
                // 최상단에서 시작한 제스처의 "아래로" 잔여만 시트에 넘긴다(닫기). 그 외(가드 제스처
                // 전부 + 리스트 끝의 위쪽 잔여)는 삼켜서 시트가 반응하지 않게 한다.
                if (!guarded && available.y > 0f) Offset.Zero else available

            /** 리스트 자체의 플링은 그대로 살린다(여기서 속도를 뺏지 않는다). */
            override suspend fun onPreFling(available: Velocity): Velocity {
                // 드래그가 끝났다 — 다음 제스처는 새로 판정한다([guarded]는 플링 구간까지 유지).
                gestureActive = false
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val guardedGesture = guarded
                guarded = false
                gestureActive = false
                // 가드 제스처면 남은 속도까지 삼켜 시트가 플링으로 닫히지 않게 한다.
                return if (guardedGesture) available else Velocity.Zero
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
