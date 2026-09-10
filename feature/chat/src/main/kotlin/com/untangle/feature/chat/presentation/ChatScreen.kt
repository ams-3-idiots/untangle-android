package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.component.ChatCardDetailSheet
import com.untangle.feature.chat.presentation.component.ChatEntryChips
import com.untangle.feature.chat.presentation.component.ChatInputStrip
import com.untangle.feature.chat.presentation.component.ChatMessageItem
import com.untangle.feature.chat.presentation.component.ChatStepEditSheet
import com.untangle.feature.chat.presentation.component.ChatTaskEditSheet
import com.untangle.feature.chat.presentation.component.ChoicePillList
import com.untangle.feature.chat.presentation.component.SplitOptionsPanel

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
    // 「할 일 수정」 시트가 열린 쪼개기 카드 — 시트는 순수 UI라 상태를 ViewModel로 올릴 것이 없고,
    // 편집은 한 번에 하나라 화면이 id 하나만 든다.
    var editingCardId by rememberSaveable { mutableStateOf<String?>(null) }
    // AI 고지는 프로세스 수명 동안 단 1회만 보인다 — `aiDisclosureConsumed`가 top-level 변수라
    // 시트를 닫고 다시 열어도 되살아나지 않는다. 아래 pointerInput의 첫 상호작용이 끈다.
    var disclosureVisible by remember { mutableStateOf(!aiDisclosureConsumed) }

    // 개수만 보면 타이핑→결과처럼 **개수가 같은 교체**를 놓친다 — 그 턴은 선택지가 함께 떠
    // 리스트 영역이 줄어들므로 방금 온 응답이 잘린 채 남는다. 뒤집힌 리스트에서 대화의 끝은 0이다.
    val lastMessage = messages.lastOrNull()
    LaunchedEffect(messages.size, lastMessage) {
        listState.scrollToItem(0)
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
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            // 첫 포인터 이벤트에서 AI 고지를 끈다 — Initial 패스에서 관찰만 하고 소비하지
            // 않아야 탭·스크롤·드래그·입력 전부가 그 이벤트를 그대로 받는다.
            .pointerInput(Unit) {
                awaitPointerEventScope { awaitPointerEvent(PointerEventPass.Initial) }
                disclosureVisible = false
                aiDisclosureConsumed = true
            },
    ) {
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
        val sheetHeight = resolveSheetContentHeight(maxHeight, baseHeight)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .background(UntangleTheme.colors.background.gray)
                .imePadding(),
        ) {
            // 아래 고정 리스트다(`reverseLayout`) — 대화의 끝이 뷰포트 바닥에 못 박혀, 키보드가
            // 오르내려 높이가 바뀌어도 마지막 메시지가 가려지지 않는다. 대신 **항목을 역순으로
            // 공급**해야 시간 순서가 위→아래로 읽힌다: index 0 = 대화의 끝(꼬리 액션).
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .nestedScroll(rememberTranscriptDragGuard(listState)),
                // 위 여백은 첫 AI 턴의 탱글이가 시트 핸들에 붙어 보이지 않게 띄운다 — 되돌리기
                // 아이콘은 오버레이라 자리를 만들어 주지 않는다. 뒤집혀도 이 값은 화면 기준이다.
                // 아래 여백만 AI 고지가 떠 있는 동안 그 한 줄을 비켜 준다 — 아래 고정 리스트라
                // 대화의 끝이 바닥에 붙어 있어, 비켜 주지 않으면 라벨이 마지막 항목 위에 겹친다.
                contentPadding = PaddingValues(
                    start = UntangleTheme.dimens.gutter,
                    end = UntangleTheme.dimens.gutter,
                    top = UntangleTheme.dimens.gutter,
                    bottom = if (disclosureVisible) 8.dp + DISCLOSURE_FLOAT_OFFSET else 8.dp,
                ),
                // 한 턴 안(연속 AI 버블·버블→카드)은 8dp로 붙고, 턴이 바뀌는 자리만 위 여백을 더해
                // 24dp가 된다 — LazyColumn 간격은 균일해서 차이는 항목 패딩이 만든다.
                verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
            ) {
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
                if (state.entryChips) {
                    item { TrailingAction { ChatEntryChips(state = state, onIntent = onIntent) } }
                }
                items(count = messages.size) { reverseIndex ->
                    val index = messages.lastIndex - reverseIndex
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
                            onEditCard = { editingCardId = it },
                        )
                    }
                }
            }

            // 턴 선택지는 전사가 아니라 입력바 위 고정 패널이다 — 액션 표면이라 스크롤백을 따라
            // 흘러가면 답할 자리를 잃는다.
            if (state.options.isNotEmpty()) {
                SplitOptionsPanel(options = state.options) { option ->
                    dismissKeyboard()
                    onIntent(ChatContract.Intent.SendTurn(option))
                }
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                ChatInputStrip(state = state, onIntent = onIntent)
                // AI 고지(Play·App Store 생성형 AI 정책 C3)는 프로세스 수명 동안 첫 상호작용
                // 전까지만, 레이아웃 높이를 뺏지 않는 floating 라벨로 뜬다.
                if (disclosureVisible) {
                    Text(
                        text = stringResource(R.string.chat_ai_disclosure),
                        style = UntangleTheme.typography.caption2,
                        color = UntangleTheme.colors.label.neutral,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = -DISCLOSURE_FLOAT_OFFSET)
                            .fillMaxWidth()
                            .padding(horizontal = UntangleTheme.dimens.gutter),
                    )
                }
            }
        }

        // 되돌리기는 전사 위에 떠 있는다 — 행으로 세우면 그 높이만큼 대화가 잘린다. 온보딩은 1회
        // 세션이라 새로 시작할 대화가 없고, 되돌릴 발화가 없으면 버튼도 없다.
        if (!state.onboarding && state.undoVisible) {
            UntangleIconButton(
                icon = ImageVector.vectorResource(R.drawable.ic_chat_undo),
                onClick = { onIntent(ChatContract.Intent.RequestRestart) },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = UntangleTheme.dimens.gutter, top = UntangleTheme.dimens.space3),
                contentDescription = stringResource(R.string.chat_sheet_cd_refresh),
                style = UntangleIconButtonStyle.Plain,
                size = UNDO_BUTTON_SIZE,
                enabled = !state.thinking,
            )
        }
    }

    // 시트는 자체 window라 전사 위에 nested로 뜬다. 대상은 아직 기기에 없는 카드 초안이므로
    // 확정값은 Room이 아니라 인텐트로 그 카드에 되돌아간다.
    editingCardId?.let { id ->
        messages.filterIsInstance<ChatMessage.SplitCard>().find { it.id == id }?.let { card ->
            ChatTaskEditSheet(
                parent = card.parent,
                subtasks = card.subtasks,
                onConfirm = { parent, subtasks ->
                    onIntent(ChatContract.Intent.EditSplitCard(id, parent, subtasks))
                    editingCardId = null
                },
                onDismiss = { editingCardId = null },
            )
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

/** 되돌리기 오버레이 버튼(Figma Btn/Undo 44 프레임 · 24 글리프 — 아톰은 글리프를 절반으로 잡는다). */
private val UNDO_BUTTON_SIZE = 44.dp

/** AI 고지가 입력바 위로 떠오르는 양 — 라벨 한 줄 + 입력바 상단 패딩. */
private val DISCLOSURE_FLOAT_OFFSET = 20.dp

/** AI 고지를 이미 보여줬는가 — 프로세스 스코프라 시트를 새로 열어도 초기화되지 않는다. */
private var aiDisclosureConsumed = false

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
 * 시트 콘텐츠 높이 — 얼린 [base]의 90%를 쓰되 **[measured]에 남기는 윗여백은 항상 같다**. 그 여백이
 * 시트 상단 라운드가 사는 자리다: 콘텐츠가 가용 높이를 다 쓰면 M3가 Expanded 앵커를 0으로 잡아 시트가
 * 화면 맨 위에 붙고, 라운드가 상태바·기기 곡률 뒤로 사라진다(키보드가 올라온 프레임이 정확히 그 경우).
 * 여백이 프레임마다 같은 값이라 드래그 앵커는 키보드 애니메이션 내내 움직이지 않는다.
 */
internal fun resolveSheetContentHeight(measured: Dp, base: Dp): Dp =
    (measured - base * (1f - SHEET_HEIGHT_FRACTION)).coerceAtLeast(0.dp)

/**
 * `LazyColumn`은 소비 못 한 잔여 delta를 부모(앱 소유 `ModalBottomSheet`)로 넘기는 게 기본이라,
 * 대화 중간에서 아래로 끌다 리스트가 맨 위에 닿는 순간 시트가 닫히고 리스트 끝에선 잔여 delta에
 * 시트가 떨렸다. 판정은 **제스처 시작 시점**에 한 번, 드래그+플링이 끝나는 지점에서 해제한다.
 *
 * 뒤집힌 리스트(`reverseLayout`)에서 화면 위쪽 = 인덱스가 커지는 쪽이라, "더 위로 갈 데가 있는가"는
 * `canScrollForward`가 답한다.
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
                    startedScrollable = listState.canScrollForward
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
                    !listState.canScrollForward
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
