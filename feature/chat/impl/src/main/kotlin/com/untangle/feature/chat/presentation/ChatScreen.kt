package com.untangle.feature.chat.presentation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.EditSheet
import com.untangle.core.ui.component.EditSheetSchedule
import com.untangle.core.ui.component.EditSheetSubtask
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.feature.chat.R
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
import com.untangle.feature.chat.presentation.util.plannedDateLabel
import com.untangle.feature.chat.presentation.util.schedule
import com.untangle.feature.chat.presentation.util.toEditDraft
import com.untangle.feature.chat.presentation.util.updateSchedule
import java.util.UUID
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy

@Composable
internal fun ChatScreen(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    onMicClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val messages = state.messages
    val disclosureFloatOffset = UntangleTheme.dimens.space2
    // 「할 일 수정」 시트가 열린 쪼개기 카드 — 시트는 순수 UI라 상태를 ViewModel로 올릴 것이 없고,
    // 편집은 한 번에 하나라 화면이 id 하나만 든다.
    var editingCardId by rememberSaveable { mutableStateOf<String?>(null) }
    // AI 고지는 프로세스 수명 동안 단 1회만 보인다 — `aiDisclosureConsumed`가 top-level 변수라
    // 탭을 떠났다 돌아와도 되살아나지 않는다. 아래 pointerInput의 첫 상호작용이 끈다.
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

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(UntangleTheme.colors.background.gray)
            .statusBarsPadding()
            .testTag(CHAT_SCREEN_TEST_TAG)
            // 첫 포인터 이벤트에서 AI 고지를 끈다 — Initial 패스에서 관찰만 하고 소비하지
            // 않아야 탭·스크롤·드래그·입력 전부가 그 이벤트를 그대로 받는다.
            .pointerInput(Unit) {
                awaitPointerEventScope { awaitPointerEvent(PointerEventPass.Initial) }
                disclosureVisible = false
                aiDisclosureConsumed = true
            },
    ) {
        val density = LocalDensity.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            ChatHeader(state = state, onIntent = onIntent)
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                // 아래 고정 리스트다(`reverseLayout`) — 대화의 끝이 뷰포트 바닥에 못 박혀, 키보드가
                // 오르내려 높이가 바뀌어도 마지막 메시지가 가려지지 않는다. 대신 **항목을 역순으로
                // 공급**해야 시간 순서가 위→아래로 읽힌다: index 0 = 대화의 끝(꼬리 액션).
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    // 뒤집힌 리스트라 forward가 위쪽 끝, backward가 아래쪽 끝이다.
                    modifier = Modifier
                        .fillMaxSize()
                        .blurredEdges(
                            top = listState.canScrollForward,
                            bottom = listState.canScrollBackward,
                        ),
                    contentPadding = PaddingValues(
                        start = UntangleTheme.dimens.gutter,
                        end = UntangleTheme.dimens.gutter,
                        top = UntangleTheme.dimens.space4,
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
                                    val targetId = state.splitTargets.firstOrNull { it.title == title }?.id
                                    onIntent(ChatContract.Intent.SendTurn(splitRequestText(title), targetId))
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
                ChatInputStrip(state = state, onIntent = onIntent, onMicClick = onMicClick)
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

    // 편집 시트는 자체 window라 전사 위에 뜬다. 대상은 아직 기기에 없는 카드 초안이므로
    // 확정값은 Room이 아니라 인텐트로 그 카드에 되돌아간다.
    editingCardId?.let { id ->
        messages.filterIsInstance<MessageUiState.SplitCard>().find { it.id == id }?.let { card ->
            SplitCardEditSheet(
                parent = card.parent,
                subtasks = card.subtasks,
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

// 목록 밖에 두어야 스크롤해도 자리를 지킨다. 탱글 얼굴과 이름에는 클릭을 붙이지 않는다.
@Composable
private fun ChatHeader(state: ChatContract.State, onIntent: (ChatContract.Intent) -> Unit) {
    val colors = UntangleTheme.colors
    Box(modifier = Modifier.fillMaxWidth()) {
        if (state.undoVisible) {
            UntangleIconButton(
                icon = ImageVector.vectorResource(R.drawable.ic_chat_undo),
                onClick = { onIntent(ChatContract.Intent.RequestRestart) },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = UntangleTheme.dimens.space5, top = UntangleTheme.dimens.space1),
                contentDescription = stringResource(R.string.chat_cd_refresh),
                style = UntangleIconButtonStyle.Plain,
                size = UntangleTheme.dimens.space12,
                enabled = !state.loading,
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = UntangleTheme.dimens.space1),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(UntangleTheme.dimens.space10)
                    .clip(CircleShape)
                    .background(colors.background.basic)
                    .border(UntangleTheme.dimens.hairline, colors.line.grid, CircleShape),
            ) {
                TangleFace(eyesUp = true, modifier = Modifier.clip(CircleShape), size = UntangleTheme.dimens.space7)
            }
            Text(
                text = stringResource(R.string.chat_header_name),
                style = UntangleTheme.typography.caption1,
                color = colors.label.neutral,
            )
        }
    }
}

/**
 * 대화가 위·아래 끝에서 흐려지며 사라진다 — 끝 띠([EDGE_BAND])에서 선명한 원본은 끝으로 갈수록 투명해지고
 * 그 자리를 흐린 사본이 잠깐 채웠다가 함께 사라진다. 그 끝 너머에 가려진 내용이 있을 때만 켜서, 끝까지 내린
 * 대화의 마지막 메시지는 흐려지지 않는다. RenderEffect가 없는 API 30 이하에서는 흐림 없이 투명해지기만 한다.
 */
@Composable
private fun Modifier.blurredEdges(top: Boolean, bottom: Boolean): Modifier {
    val topStrength by animateFloatAsState(if (top) 1f else 0f, label = "topEdge")
    val bottomStrength by animateFloatAsState(if (bottom) 1f else 0f, label = "bottomEdge")
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val band = EDGE_BAND.toPx().coerceAtMost(size.height / 2)
            val blur = EDGE_BLUR.toPx()
            val content = obtainGraphicsLayer()
            val topBand = obtainGraphicsLayer()
            val bottomBand = obtainGraphicsLayer()
            listOf(topBand, bottomBand).forEach {
                it.renderEffect = BlurEffect(blur, blur, TileMode.Decal)
                it.compositingStrategy = LayerCompositingStrategy.Offscreen
            }
            val bandSize = IntSize(size.width.toInt(), band.toInt())
            val bandMask = Brush.verticalGradient(
                0f to Color.Transparent,
                0.5f to Color.Black.copy(alpha = EDGE_BLUR_PEAK),
                1f to Color.Transparent,
            )
            val edge = band / size.height
            onDrawWithContent {
                content.record { this@onDrawWithContent.drawContent() }
                drawLayer(content)
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 1f - topStrength),
                        edge to Color.Black,
                        1f - edge to Color.Black,
                        1f to Color.Black.copy(alpha = 1f - bottomStrength),
                    ),
                    blendMode = BlendMode.DstIn,
                )
                topBand.alpha = topStrength
                topBand.record(bandSize) {
                    drawLayer(content)
                    drawRect(bandMask, blendMode = BlendMode.DstIn)
                }
                drawLayer(topBand)
                bottomBand.alpha = bottomStrength
                bottomBand.record(bandSize) {
                    translate(top = band - size.height) { drawLayer(content) }
                    drawRect(bandMask, blendMode = BlendMode.DstIn)
                }
                translate(top = size.height - band) { drawLayer(bottomBand) }
            }
        }
}

private val EDGE_BAND = 40.dp
private val EDGE_BLUR = 8.dp
private const val EDGE_BLUR_PEAK = 0.6f

/** AI 고지를 이미 보여줬는가 — 프로세스 스코프라 화면을 다시 만들어도 초기화되지 않는다. */
private var aiDisclosureConsumed = false

/** 위쪽 끝으로 치는 거리(항목 수) — 닿기 조금 전에 불러와 스크롤이 벽에 부딪히지 않게 한다. */
private const val LOAD_MORE_THRESHOLD = 5

// :baselineprofile이 이 문자열을 복제해 채팅 탭 도착을 기다린다.
private const val CHAT_SCREEN_TEST_TAG = "chat_screen"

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
 * 한 턴의 시작인가 — 연속 AI 발화와 그 턴에 딸린 카드·피드백은 이어지는 것으로 본다.
 */
private fun MessageUiState.startsTurnGroup(previous: MessageUiState?): Boolean = when (this) {
    is MessageUiState.Ai -> previous !is MessageUiState.Ai
    is MessageUiState.User, MessageUiState.Typing, is MessageUiState.System, is MessageUiState.SaveNotice -> true
    else -> false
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
 * @param canDeleteExistingSubtasks 카드의 하위 작업 삭제 메뉴를 여는지 — 새 부모 카드이거나 기준선이 실린
 * 카드면 연다(기준선 단계는 저장이 지우고, AI가 새로 제안한 단계는 저장하지 않으면 그만이다). 기준선 키가
 * 없던 옛 카드는 저장이 지우지 못해 숨긴다.
 */
@Composable
private fun SplitCardEditSheet(
    parent: TaskUiState,
    subtasks: List<SubtaskUiState>,
    canDeleteExistingSubtasks: Boolean,
    onConfirm: (TaskUiState, List<SubtaskUiState>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val origin = remember(parent.id) { parent.toEditDraft(subtasks) }
    var draft by remember(parent.id) { mutableStateOf(origin) }
    val today = remember { logicalToday() }
    val isDirty = draft != origin
    var discardVisible by remember { mutableStateOf(false) }
    val undeletableIds = remember(origin, canDeleteExistingSubtasks) {
        if (canDeleteExistingSubtasks) emptySet<String>() else origin.subtasks.map { it.id }.toSet()
    }
    fun updateSubtasks(change: (List<SubtaskUiState>) -> List<SubtaskUiState>) {
        draft = draft.copy(subtasks = change(draft.subtasks))
    }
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
                val confirmed = draft.copy(title = draft.title.trim().ifEmpty { origin.title })
                onConfirm(confirmed.applyTo(parent), confirmed.subtasks)
            } else {
                onDismiss()
            }
        },
        onDiscard = onDismiss,
        schedule = EditSheetSchedule(
            day = draft.plannedFor,
            dayLabel = draft.plannedFor?.let { context.plannedDateLabel(it, today) }
                ?: context.getString(R.string.chat_card_edit_date_none),
            today = today,
            startTime = draft.startTime,
            remindBeforeMinutes = draft.schedule.reminderInterval(),
            remindAt = draft.remindAt?.toWallClockTime(),
            onChange = { day, time, before -> draft = draft.updateSchedule { it.withSchedule(day, time, before) } },
            onStartTimeChange = { time ->
                draft = draft.updateSchedule { it.withSchedule(it.day, time, it.reminderInterval()) }
            },
            onReminderChange = { before -> draft = draft.updateSchedule { it.withReminderBefore(before) } },
            onClear = { draft = draft.updateSchedule { it.withSchedule(null, null, null) } },
        ),
    )
}

@Preview
@Composable
private fun ChatScreenPreview() {
    UntangleTheme {
        ChatScreen(
            state = ChatContract.State(),
            onIntent = {},
            onMicClick = {},
        )
    }
}
