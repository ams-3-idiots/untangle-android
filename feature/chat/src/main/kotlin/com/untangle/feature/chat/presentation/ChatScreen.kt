package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.EditSheet
import com.untangle.core.ui.component.EditSheetSchedule
import com.untangle.core.ui.component.EditSheetSubtask
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.feature.chat.R
import com.untangle.feature.chat.domain.model.toPlannedDateOrNull
import com.untangle.feature.chat.presentation.component.ChatEntryChips
import com.untangle.feature.chat.presentation.component.ChatInputStrip
import com.untangle.feature.chat.presentation.component.ChatMessageItem
import com.untangle.feature.chat.presentation.component.ChoicePillList
import com.untangle.feature.chat.presentation.component.SplitOptionsPanel
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.constants.splitRequestText
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import com.untangle.feature.chat.presentation.util.applyTo
import com.untangle.feature.chat.presentation.util.clearDate
import com.untangle.feature.chat.presentation.util.plannedDateLabel
import com.untangle.feature.chat.presentation.util.reminderInterval
import com.untangle.feature.chat.presentation.util.toEditDraft
import com.untangle.feature.chat.presentation.util.unpinDefaultDay
import com.untangle.feature.chat.presentation.util.withReminderBefore
import com.untangle.feature.chat.presentation.util.withSchedule
import com.untangle.feature.chat.presentation.util.withStartTime
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

@Composable
internal fun ChatScreen(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    handle: @Composable () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val messages = state.messages
    val disclosureFloatOffset = UntangleTheme.dimens.space2
    val topBarHeight = UntangleTheme.dimens.space3 + UntangleTheme.dimens.space12
    // 「할 일 수정」 시트가 열린 쪼개기 카드 — 시트는 순수 UI라 상태를 ViewModel로 올릴 것이 없고,
    // 편집은 한 번에 하나라 화면이 id 하나만 든다.
    var editingCardId by rememberSaveable { mutableStateOf<String?>(null) }
    // AI 고지는 프로세스 수명 동안 단 1회만 보인다 — `aiDisclosureConsumed`가 top-level 변수라
    // 시트를 닫고 다시 열어도 되살아나지 않는다. 아래 pointerInput의 첫 상호작용이 끈다.
    var disclosureVisible by remember { mutableStateOf(!aiDisclosureConsumed) }
    var optionsPanelHeight by remember { mutableStateOf(0.dp) }

    // 대화 꼬리가 **다른 항목**이 될 때만 끝으로 내린다 — 개수로 보면 위로 더 불러온 행에도 끌려 내려가고,
    // 타이핑→결과처럼 개수가 같은 교체를 놓친다(그 턴은 선택지 패널이 함께 떠 아래 여백이 늘어 방금 온 응답이
    // 패널 뒤에 가린 채 남는다). 뒤집힌 리스트에서 대화의 끝은 0이다.
    val tailKey = messages.lastIndex.takeIf { it >= 0 }?.let { state.messageKey(it) }
    LaunchedEffect(tailKey) {
        listState.scrollToItem(0)
    }

    // 위쪽 끝(뒤집힌 리스트의 큰 인덱스) 근처에 **들어설 때** 한 번만 — 머무는 동안 프레임마다 보내지 않는다.
    val currentOnIntent by rememberUpdatedState(onIntent)
    LaunchedEffect(listState) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val top = layout.visibleItemsInfo.lastOrNull()?.index ?: return@snapshotFlow false
            top >= layout.totalItemsCount - LOAD_MORE_THRESHOLD
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { currentOnIntent(ChatContract.Intent.LoadMore) }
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
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                // 아래 고정 리스트다(`reverseLayout`) — 대화의 끝이 뷰포트 바닥에 못 박혀, 키보드가
                // 오르내려 높이가 바뀌어도 마지막 메시지가 가려지지 않는다. 대신 **항목을 역순으로
                // 공급**해야 시간 순서가 위→아래로 읽힌다: index 0 = 대화의 끝(꼬리 액션).
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(rememberTranscriptDragGuard(listState)),
                    // 아래 여백은 위에 떠 있는 AI 고지와 선택지 패널을 비켜 준다 — 아래 고정 리스트라
                    // 대화의 끝이 바닥에 붙어 있어, 비켜 주지 않으면 그 위에 마지막 항목이 겹친다.
                    contentPadding = PaddingValues(
                        start = UntangleTheme.dimens.gutter,
                        end = UntangleTheme.dimens.gutter,
                        top = topBarHeight,
                        bottom = UntangleTheme.dimens.space2 +
                            (if (disclosureVisible) disclosureFloatOffset else 0.dp) +
                            if (state.options.isNotEmpty()) optionsPanelHeight else 0.dp,
                    ),
                    // 한 턴 안(연속 AI 버블·버블→카드)은 8dp로 붙고, 턴이 바뀌는 자리만 위 여백을 더해
                    // 24dp가 된다 — LazyColumn 간격은 균일해서 차이는 항목 패딩이 만든다.
                    verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
                ) {
                    if (state.splitPickVisible) {
                        item(key = "split_candidates") {
                            TrailingAction {
                                ChoicePillList(labels = state.splitTargets.map { it.title }) { title ->
                                    dismissKeyboard()
                                    onIntent(ChatContract.Intent.SendTurn(splitRequestText(title)))
                                }
                            }
                        }
                    }
                    if (state.entryChips) {
                        item(key = "entry_chips") {
                            TrailingAction { ChatEntryChips(state = state, onIntent = onIntent) }
                        }
                    }
                    items(
                        count = messages.size,
                        key = { reverseIndex ->
                            val index = messages.lastIndex - reverseIndex
                            state.messageKey(index)
                        },
                    ) { reverseIndex ->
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
                                turnId = if (message is MessageUiState.DumpCard || message is MessageUiState.SplitCard) {
                                    (messages.subList(0, index).lastOrNull { it is MessageUiState.Ai } as? MessageUiState.Ai)?.id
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

                // 상단은 배경 없이 대화 위에 떠 있어 대화가 손잡이·아이콘 뒤로 지나간다. 빈 pointerInput이 이
                // 줄의 터치를 아래 대화 대신 받아 시트로 넘긴다 — 없으면 손잡이를 끌 때 대화가 스크롤된다.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topBarHeight)
                        .pointerInput(Unit) {},
                ) {
                    handle()
                    if (state.undoVisible) {
                        UntangleIconButton(
                            icon = ImageVector.vectorResource(R.drawable.ic_chat_undo),
                            onClick = { onIntent(ChatContract.Intent.RequestRestart) },
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = UntangleTheme.dimens.space5, top = UntangleTheme.dimens.space3),
                            contentDescription = stringResource(R.string.chat_sheet_cd_refresh),
                            style = UntangleIconButtonStyle.Plain,
                            size = UntangleTheme.dimens.space12,
                            enabled = !state.loading,
                        )
                    }
                    UntangleIconButton(
                        icon = UntangleIcons.X,
                        onClick = onClose,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = UntangleTheme.dimens.space5, top = UntangleTheme.dimens.space3),
                        contentDescription = stringResource(R.string.chat_cd_close),
                        style = UntangleIconButtonStyle.Plain,
                        size = UntangleTheme.dimens.space12,
                    )
                }

                // 턴 선택지는 전사가 아니라 입력바 위 고정 패널이다 — 액션 표면이라 스크롤백을 따라
                // 흘러가면 답할 자리를 잃는다. 배경 없이 대화 위에 떠서 대화가 그 뒤로 지나간다.
                if (state.options.isNotEmpty()) {
                    SplitOptionsPanel(
                        options = state.options,
                        onSelect = { option ->
                            dismissKeyboard()
                            onIntent(ChatContract.Intent.SendTurn(option))
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .onSizeChanged { optionsPanelHeight = with(density) { it.height.toDp() } },
                    )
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
                            .offset(y = -disclosureFloatOffset)
                            .fillMaxWidth()
                            .padding(horizontal = UntangleTheme.dimens.gutter),
                    )
                }
            }
        }
    }

    // 시트는 자체 window라 전사 위에 nested로 뜬다. 대상은 아직 기기에 없는 카드 초안이므로
    // 확정값은 Room이 아니라 인텐트로 그 카드에 되돌아간다.
    editingCardId?.let { id ->
        messages.filterIsInstance<MessageUiState.SplitCard>().find { it.id == id }?.let { card ->
            SplitCardEditSheet(
                parent = card.parent,
                subtasks = card.subtasks,
                sentDay = card.baseline?.plannedFor.toPlannedDateOrNull(),
                canDeleteExistingSubtasks = card.baseline == null || card.baselineSubtasks != null,
                onConfirm = { parent, subtasks ->
                    onIntent(ChatContract.Intent.EditSplitCard(id, parent, subtasks))
                    editingCardId = null
                },
                onDismiss = { editingCardId = null },
            )
        }
    }

    if (state.restartDialogVisible) {
        UntangleDialog(
            title = stringResource(R.string.chat_restart_dialog_title),
            onConfirm = { onIntent(ChatContract.Intent.ConfirmRestart) },
            onDismissRequest = { onIntent(ChatContract.Intent.DismissRestart) },
            text = stringResource(R.string.chat_restart_dialog_body),
            confirmLabel = stringResource(R.string.chat_restart_dialog_confirm),
        )
    }

    if (state.reportTarget != null) {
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

/** AI 고지를 이미 보여줬는가 — 프로세스 스코프라 시트를 새로 열어도 초기화되지 않는다. */
private var aiDisclosureConsumed = false

/** 위쪽 끝으로 치는 거리(항목 수) — 닿기 조금 전에 불러와 스크롤이 벽에 부딪히지 않게 한다. */
private const val LOAD_MORE_THRESHOLD = 5

/** 저장 행은 seq, live 마커는 고정 문자열 — 위로 올려 둔 채 새 행이 붙거나 더 불러와도 보던 항목이 밀리지 않는다. */
private fun ChatContract.State.messageKey(index: Int): Any = sessionHistory.historySeqs.getOrNull(index) ?: "typing"

/**
 * 대화 꼬리의 액션 표면(진입 칩·쪼개기 후보 pill) — 방금 온 말풍선에 바싹 붙으면 무엇에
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
private fun MessageUiState.startsTurnGroup(previous: MessageUiState?): Boolean = when (this) {
    is MessageUiState.Ai -> previous !is MessageUiState.Ai
    is MessageUiState.User, MessageUiState.Typing, is MessageUiState.System, is MessageUiState.SaveNotice -> true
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
 * `LazyColumn`은 소비 못 한 잔여 delta를 부모 `ModalBottomSheet`로 넘기는 게 기본이라,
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

/**
 * 쪼개기 결과 카드의 **저장 전 초안**을 고친다. Room·서버에 닿지 않으므로 초안은 여기 로컬이고 ✓(확정)만이
 * [onConfirm]으로 되돌려 준다.
 *
 * @param sentDay 이 턴에 보낸 부모의 날짜. 응답은 기존 부모의 날짜를 돌려주지 않으므로(null = 그대로) 날짜 없는
 * 카드는 이 날을, 없으면 논리적 오늘을 기본 날로 쓴다 — 다른 날 일정에 시각만 정해도 오늘로 옮겨지지 않게.
 * @param canDeleteExistingSubtasks 카드의 하위 작업 삭제 메뉴를 여는지 — 새 부모 카드이거나 기준선이 실린
 * 카드면 연다(기준선 단계는 저장이 지우고, AI가 새로 제안한 단계는 저장하지 않으면 그만이다). 기준선 키가
 * 없던 옛 카드는 저장이 지우지 못해 숨긴다.
 */
@Composable
private fun SplitCardEditSheet(
    parent: TaskUiState,
    subtasks: List<SubtaskUiState>,
    sentDay: LocalDate?,
    canDeleteExistingSubtasks: Boolean,
    onConfirm: (TaskUiState, List<SubtaskUiState>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val origin = remember(parent.id) { parent.toEditDraft(subtasks) }
    var draft by remember(parent.id) { mutableStateOf(origin) }
    val today = remember { logicalToday() }
    val defaultDay = sentDay ?: today
    val settled = draft.unpinDefaultDay(origin, defaultDay)
    val isDirty = settled != origin
    var discardVisible by remember { mutableStateOf(false) }
    val undeletableIds = remember(origin, canDeleteExistingSubtasks) {
        if (canDeleteExistingSubtasks) emptySet<String>() else origin.subtasks.map { it.id }.toSet()
    }
    fun updateSubtasks(change: (List<SubtaskUiState>) -> List<SubtaskUiState>) {
        draft = draft.copy(subtasks = change(draft.subtasks))
    }
    // 날짜가 없는 부모도 줄에는 기본 날을 보인다 — 초안의 날짜는 사용자가 정하기 전까지 null이다.
    val shownDay = if (draft.dateCleared) null else draft.plannedFor ?: defaultDay

    EditSheet(
        title = draft.title,
        onTitleChange = { draft = draft.copy(title = it) },
        estimatedMinutes = draft.minutes,
        onEstimateChange = { draft = draft.copy(minutes = it) },
        // 카드가 실어 나르는 배열 순서(=실행 순서)를 재정렬하지 않는다.
        subtasks = draft.subtasks.map { EditSheetSubtask(it.id, it.title, it.isDone, canDelete = it.id !in undeletableIds) },
        onAddSubtask = { title -> updateSubtasks { it + SubtaskUiState(id = UUID.randomUUID().toString(), title = title) } },
        onRenameSubtask = { id, title -> updateSubtasks { steps -> steps.map { if (it.id == id) it.copy(title = title) else it } } },
        onToggleSubtask = { id -> updateSubtasks { steps -> steps.map { if (it.id == id) it.copy(isDone = !it.isDone) else it } } },
        onDeleteSubtask = { id -> updateSubtasks { steps -> steps.filterNot { it.id == id } } },
        memo = draft.memo,
        onMemoChange = { draft = draft.copy(memo = it) },
        isDirty = isDirty,
        isDiscardDialogVisible = discardVisible,
        onRequestClose = { if (isDirty) discardVisible = true else onDismiss() },
        onSave = {
            // 손대지 않은 ✓가 서버 제목의 앞뒤 공백을 trim해 하지 않은 수정으로 기록되지 않게 한다.
            if (isDirty) {
                val confirmed = settled.copy(title = settled.title.trim().ifEmpty { origin.title })
                onConfirm(confirmed.applyTo(parent), confirmed.subtasks)
            } else {
                onDismiss()
            }
        },
        onDiscard = onDismiss,
        schedule = EditSheetSchedule(
            day = shownDay,
            dayLabel = shownDay?.let { context.plannedDateLabel(it, today) }
                ?: context.getString(R.string.chat_card_date_none),
            today = today,
            startTime = draft.startTime,
            remindBeforeMinutes = draft.reminderInterval(),
            remindAt = draft.remindAt?.toWallClockTime(),
            onChange = { day, time, before -> draft = draft.withSchedule(day, time, before) },
            onStartTimeChange = { draft = draft.withStartTime(it, defaultDay) },
            onReminderChange = { draft = draft.withReminderBefore(it) },
            onClear = { draft = draft.clearDate() },
        ),
    )
}
