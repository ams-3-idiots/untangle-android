package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.component.ChatCardDetailSheet
import com.untangle.feature.chat.presentation.component.ChatEntryChips
import com.untangle.feature.chat.presentation.component.ChatInputStrip
import com.untangle.feature.chat.presentation.component.ChatMessageItem
import com.untangle.feature.chat.presentation.component.ChatStepEditSheet
import com.untangle.feature.chat.presentation.component.ChoicePillList

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatScreen(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // 옛 진입 UI(안내 버블·2칩 마커·모드 전환 라벨)는 개정 경로에서 그리지 않는다 — 리듀서는 아직
    // 얹지만(#309에서 제거) 화면이 소비하지 않으면 새 인사·칩과 두 벌로 보이지 않는다.
    val messages = if (state.onboarding) {
        state.messages
    } else {
        state.messages.filterNot(ChatMessage::isLegacyEntryMarker)
    }
    // 대화 꼬리에 붙는 액션 표면(진입 칩·쪼개기 후보·선택지)의 개수 — 스크롤 목표가 이걸 빼먹으면
    // 방금 뜬 pill이 화면 밖에 남는다.
    val trailingCount = listOfNotNull(
        state.entryChips.takeIf { it },
        state.splitCandidates?.let { true },
        state.options.isNotEmpty().takeIf { it },
        state.splitOptions.isNotEmpty().takeIf { it },
    ).size
    val itemCount = messages.size + trailingCount
    val imeVisible = WindowInsets.isImeVisible

    // 개수만 보면 타이핑→결과처럼 **개수가 같은 교체**를 놓친다 — 그 턴은 선택지가 함께 떠
    // 리스트 영역이 줄어들므로 방금 온 응답이 잘린 채 남는다.
    val lastMessage = messages.lastOrNull()
    LaunchedEffect(itemCount, lastMessage) {
        listState.animateScrollToEnd(itemCount)
    }
    // 키보드가 내려갈 때는 스크롤하지 않는다(스크롤백을 읽던 중일 수 있다) — 위 트리거와 한 effect로
    // 묶으면 false 전이에도 함께 발화한다.
    LaunchedEffect(imeVisible) {
        if (imeVisible) listState.animateScrollToEnd(itemCount)
    }

    // 챗은 자체 window(`ModalBottomSheet`)라 바깥 컴포지션에서 읽은 핸들은 메인 window를 가리켜 IME를
    // 내리지 못한다 — 시트 콘텐츠 안에서 읽고, `hide()`(현재 입력 세션에 위임) → `clearFocus` 순서.
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }

    // 높이는 **열릴 때 한 번 잰** 가용 높이로 얼린다 — `fillMaxHeight(fraction)`은 키보드 애니메이션
    // 매 프레임 재측정돼 시트 드래그 앵커가 제스처 중 재산정되고, 화면이 떨리다 Hidden으로 미끄러진다.
    // 얼리는 값은 [resolveSheetBaseHeight]가 **키보드가 실제로 뺏은 만큼만** 되돌린 높이다 — 시트
    // 콘텐츠 인셋 `safeDrawing`은 `union(systemBars, ime, displayCutout)`의 `maxOf`라, 키보드는 하단
    // 인셋에 더해지는 게 아니라 내비게이션 바 자리를 **대체**한다. `nonImeBottom`을 같은 union으로
    // 넘겨 그 계산과 대칭을 맞춘다 — IME 전체를 되더하면 내비게이션 바 높이만큼 과대평가된다.
    // `WindowInsets.ime`는 시트가 인셋을 소비해도 실제 키보드 높이를 준다(홀더 원본).
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val imeBottom = with(density) { WindowInsets.ime.getBottom(density).toDp() }
        val nonImeBottom = with(density) {
            WindowInsets.systemBars.union(WindowInsets.displayCutout).getBottom(density).toDp()
        }
        // 초기값은 여기서 잡는다 — effect를 기다리면 첫 프레임이 0 높이로 찌그러진다. 갱신만 effect로
        // 미루는 건 `BoxWithConstraints`가 `SubcomposeLayout`이라 측정 중에 상태를 쓸 수 없어서다.
        var baseHeight by remember {
            mutableStateOf(resolveSheetBaseHeight(maxHeight, imeBottom, nonImeBottom))
        }
        LaunchedEffect(maxHeight, imeBottom, nonImeBottom) {
            baseHeight = resolveSheetBaseHeight(maxHeight, imeBottom, nonImeBottom, baseHeight)
        }
        val sheetHeight = baseHeight * SHEET_HEIGHT_FRACTION
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .background(UntangleTheme.colors.background.gray)
                .imePadding(),
        ) {
            // 온보딩은 1회 세션이라 새로 시작할 대화가 없고, 되돌릴 발화가 없으면 버튼도 없다.
            if (!state.onboarding && state.undoVisible) {
                UntangleIconButton(
                    icon = UntangleIcons.Refresh,
                    onClick = { onIntent(ChatContract.Intent.RequestRestart) },
                    modifier = Modifier.padding(start = UntangleTheme.dimens.space2),
                    contentDescription = stringResource(R.string.chat_sheet_cd_refresh),
                    style = UntangleIconButtonStyle.Plain,
                    enabled = !state.thinking,
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .nestedScroll(rememberTranscriptDragGuard(listState)),
                contentPadding = PaddingValues(
                    start = UntangleTheme.dimens.gutter,
                    end = UntangleTheme.dimens.gutter,
                    top = 8.dp,
                    bottom = 8.dp,
                ),
                // 한 턴 안(연속 AI 버블·버블→카드)은 8dp로 붙고, 턴이 바뀌는 자리만 위 여백을 더해
                // 24dp가 된다 — LazyColumn 간격은 균일해서 차이는 항목 패딩이 만든다.
                verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
            ) {
                items(count = messages.size) { index ->
                    val message = messages[index]
                    val previous = messages.getOrNull(index - 1)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                top = if (index > 0 && message.startsTurnGroup(previous)) {
                                    UntangleTheme.dimens.space4
                                } else {
                                    0.dp
                                },
                            ),
                    ) {
                        ChatMessageItem(
                            message = message,
                            previous = previous,
                            // 카드는 tasks 턴의 답 — 피드백은 바로 앞 결과 버블의 턴 스코프 id에 붙는다.
                            turnId = if (message is ChatMessage.DumpCard || message is ChatMessage.SplitCard) {
                                (messages.subList(0, index).lastOrNull { it is ChatMessage.Ai } as? ChatMessage.Ai)?.id
                            } else {
                                null
                            },
                            state = state,
                            onIntent = onIntent,
                        )
                    }
                }
                if (state.entryChips) {
                    item { TrailingAction { ChatEntryChips(state = state, onIntent = onIntent) } }
                }
                state.splitCandidates?.let { candidates ->
                    item {
                        TrailingAction {
                            ChoicePillList(labels = candidates.map { it.title }) { title ->
                                dismissKeyboard()
                                onIntent(ChatContract.Intent.SendTurn(splitRequestText(title)))
                            }
                        }
                    }
                }
                if (state.options.isNotEmpty()) {
                    item {
                        TrailingAction {
                            ChoicePillList(labels = state.options) { option ->
                                dismissKeyboard()
                                onIntent(ChatContract.Intent.SendTurn(option))
                            }
                        }
                    }
                }
                // 옛 Split 턴(온보딩)의 서버 선택지 — 개정 경로의 `options`와 같은 pill로 그린다.
                if (state.splitOptions.isNotEmpty()) {
                    item {
                        TrailingAction {
                            ChoicePillList(labels = state.splitOptions) { option ->
                                dismissKeyboard()
                                onIntent(ChatContract.Intent.Send(option))
                            }
                        }
                    }
                }
            }

            // AI 고지(Play·App Store 생성형 AI 정책 C3)는 상시 노출이 원칙이고, 키보드가 하단을
            // 차지하는 동안만 예외로 숨긴다 — 대화를 읽는 순간에는 언제나 함께 보인다.
            if (!imeVisible) {
                Text(
                    text = stringResource(R.string.chat_ai_disclosure),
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
                    parentTitle = state.splitTarget ?: stringResource(R.string.chat_step_edit_default_parent_title),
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

    if (state.restartDialog) {
        UntangleDialog(
            title = stringResource(R.string.chat_restart_dialog_title),
            onConfirm = { onIntent(ChatContract.Intent.ConfirmRestart) },
            onDismissRequest = { onIntent(ChatContract.Intent.DismissRestart) },
            text = stringResource(R.string.chat_restart_dialog_body),
            confirmLabel = stringResource(R.string.chat_restart_dialog_confirm),
        )
    }

    if (state.reportTargetId != null) {
        UntangleReportSheet(
            title = stringResource(R.string.chat_report_sheet_title),
            typeOptions = reportTypeOptions(),
            notice = stringResource(R.string.chat_report_notice),
            onSubmit = { typeIndex, detailText ->
                onIntent(ChatContract.Intent.SubmitReport(typeIndex, detailText))
            },
            onDismissRequest = { onIntent(ChatContract.Intent.DismissReport) },
        )
    }
}

private const val SHEET_HEIGHT_FRACTION = 0.9f

/**
 * 대화 꼬리의 액션 표면(진입 칩·후보 pill·선택지 pill) — 방금 온 말풍선에 바싹 붙으면 무엇에
 * 답하는 것인지가 먼저 읽히지 않아 한 칸 띄운다.
 */
@Composable
private fun TrailingAction(content: @Composable () -> Unit) {
    Box(modifier = Modifier.padding(top = UntangleTheme.dimens.space2)) { content() }
}

/**
 * 한 턴의 시작인가 — 아바타 하나 아래 묶이는 연속 AI 발화와 그 턴에 딸린 카드·피드백은 이어지는
 * 것으로 본다.
 */
private fun ChatMessage.startsTurnGroup(previous: ChatMessage?): Boolean = when (this) {
    is ChatMessage.Ai -> previous !is ChatMessage.Ai
    is ChatMessage.User, ChatMessage.Typing, is ChatMessage.System -> true
    else -> false
}

/** 옛 진입 UI 마커 — 리듀서는 아직 얹지만 개정 경로 화면은 그리지 않는다(#309에서 함께 제거). */
private fun ChatMessage.isLegacyEntryMarker(): Boolean = when (this) {
    is ChatMessage.EntryChips, is ChatMessage.ModeSwitch -> true
    is ChatMessage.Ai -> id == ENTRY_ONGOING_ID || id == ENTRY_ALL_DONE_ID
    else -> false
}

/**
 * 시트 콘텐츠 인셋 `safeDrawing`은 `union(systemBars, ime, displayCutout)`의 `maxOf`라 키보드는 하단
 * 인셋에 더해지지 않고 [nonImeBottom]을 **대체**한다 — [measured]가 키보드에 잃은 양은 그 초과분뿐이고,
 * IME 전체를 되더하면 내비게이션 바 높이만큼 과대평가된다. 초과분마저 과소평가되는 IME 애니메이션
 * 중간 프레임은 [previous]와의 최대값으로 수렴시킨다.
 */
internal fun resolveSheetBaseHeight(
    measured: Dp,
    imeBottom: Dp,
    nonImeBottom: Dp,
    previous: Dp = 0.dp,
): Dp = maxOf(measured + (imeBottom - nonImeBottom).coerceAtLeast(0.dp), previous)

/**
 * 큰 `scrollOffset`으로 콘텐츠 끝 clamp를 노리면 도달 불가 지점을 향한 애니메이션이 사용자 스크롤과
 * 맞물려 실기기에서 화면이 떨린다.
 */
private suspend fun LazyListState.animateScrollToEnd(messageCount: Int) {
    if (messageCount == 0) return
    animateScrollToItem(index = messageCount - 1)
}

/**
 * `LazyColumn`은 소비 못 한 잔여 delta를 부모(앱 소유 `ModalBottomSheet`)로 넘기는 게 기본이라,
 * 대화 중간에서 아래로 끌다 리스트가 맨 위에 닿는 순간 시트가 닫히고 리스트 끝에선 잔여 delta에
 * 시트가 떨렸다. 판정은 **제스처 시작 시점**에 한 번, 드래그+플링이 끝나는 지점에서 해제한다.
 */
@Composable
private fun rememberTranscriptDragGuard(listState: LazyListState): NestedScrollConnection =
    remember(listState) {
        object : NestedScrollConnection {

            private var startedScrollable: Boolean? = null

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // source 종류를 따지지 않는다 — 드래그 식별 상수(`UserInput`)가 런타임 값과 어긋나면
                // 판정이 통째로 건너뛰어져 모든 제스처가 시트로 넘어간다(맨 위에 닿는 순간 닫힘).
                if (startedScrollable == null) {
                    startedScrollable = listState.canScrollBackward
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val handOffToSheet = startedScrollable == false &&
                    available.y > 0f &&
                    !listState.canScrollBackward
                return if (handOffToSheet) Offset.Zero else available
            }

            override suspend fun onPreFling(available: Velocity): Velocity = Velocity.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val guarded = startedScrollable != false
                startedScrollable = null
                return if (guarded) available else Velocity.Zero
            }
        }
    }

/**
 * [com.untangle.feature.chat.domain.model.ReportType] 선언 순서와 **인덱스 정렬**
 * (`ReportType.entries[typeIndex]`로 왕복) — 순서가 어긋나면 다른 유형으로 접수된다.
 */
@Composable
private fun reportTypeOptions(): List<String> = listOf(
    stringResource(R.string.chat_report_type_inaccurate),
    stringResource(R.string.chat_report_type_incomplete_response),
    stringResource(R.string.chat_report_type_content_report),
    stringResource(R.string.chat_report_type_other),
)
