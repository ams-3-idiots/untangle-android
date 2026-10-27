package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.component.BundleReopenLink
import com.untangle.feature.chat.presentation.component.ChatFeatureChips
import com.untangle.feature.chat.presentation.component.ChatGreeting
import com.untangle.feature.chat.presentation.component.ChatHeader
import com.untangle.feature.chat.presentation.component.ChatInputStrip
import com.untangle.feature.chat.presentation.component.ChatMessageItem
import com.untangle.feature.chat.presentation.component.ChoicePillList
import com.untangle.feature.chat.presentation.component.SplitCardEditSheet
import com.untangle.feature.chat.presentation.component.SplitOptionsPanel
import com.untangle.feature.chat.presentation.component.TrailingAction
import com.untangle.feature.chat.presentation.contract.BundlePanel
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.constants.PRESET_SPLIT_REQUEST
import com.untangle.feature.chat.presentation.contract.constants.splitRequestText
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.util.blurredEdges
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

@Composable
internal fun ChatScreen(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    onMicClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val messages = state.messages
    // 「할 일 수정」 시트가 열린 쪼개기 카드 — 시트는 순수 UI라 상태를 ViewModel로 올릴 것이 없고,
    // 편집은 한 번에 하나라 화면이 id 하나만 든다.
    var editingCardId by rememberSaveable { mutableStateOf<String?>(null) }
    // `aiDisclosureConsumed`가 top-level 변수라 화면을 한 번 만진 뒤에는 탭을 떠났다 돌아와도 되살아나지 않는다.
    var disclosureVisible by remember { mutableStateOf(!aiDisclosureConsumed) }
    val disclosureShown = disclosureVisible && !state.emptyConversation
    var optionsPanelHeight by remember { mutableStateOf(0.dp) }
    var headerHeight by remember { mutableStateOf(0.dp) }

    // 대화 꼬리가 **다른 항목**이 될 때만 끝으로 내린다 — 개수로 보면 위로 더 불러온 행에도 끌려 내려가고,
    // 타이핑→결과처럼 개수가 같은 교체를 놓친다(그 턴은 선택지 패널이 함께 떠 아래 여백이 늘어 방금 온 응답이
    // 패널 뒤에 가린 채 남는다). 뒤집힌 리스트에서 대화의 끝은 0이다. 패널을 닫으면 다시 보기가 꼬리 아래에
    // 새로 끼어 리스트가 보던 항목을 붙잡은 채 화면 밖에 생기므로 닫힘도 함께 본다(응답 대기로 다시 보기가
    // 잠깐 숨는 것에는 내리지 않는다).
    val tailKey = messages.lastIndex.takeIf { it >= 0 }?.let { state.messageKey(it) }
    LaunchedEffect(tailKey, state.bundleProgress?.panel == BundlePanel.CLOSED) {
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
    // 묶음이 오거나 다시 열리면 키보드를 내린다.
    LaunchedEffect(state.bundlePanelVisible) {
        if (state.bundlePanelVisible) dismissKeyboard()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(UntangleTheme.colors.background.gray)
            .statusBarsPadding()
            .testTag(CHAT_SCREEN_TEST_TAG)
            // 고지는 화면 어디든 처음 닿는 순간 사라진다 — Initial 패스에서 보기만 하고 소비하지 않아 그 터치는 원래 대상에 그대로 간다.
            // 빈 대화에서는 고지가 안 보이므로 그때의 터치로 소모하지 않는다.
            .pointerInput(disclosureShown) {
                if (!disclosureShown) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    disclosureVisible = false
                    aiDisclosureConsumed = true
                }
            },
    ) {
        val density = LocalDensity.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            // 버튼·스크롤이 소비하지 않은 탭만 여기까지 올라와 키보드를 내린다.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(Unit) { detectTapGestures { dismissKeyboard() } },
            ) {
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
                            // 위는 헤더 뒤 전체에서 흐려져 버튼 바로 아래까지 비치고, 아래는 입력바 위 얇은 띠에서만 흐려진다.
                            topBand = headerHeight + UntangleTheme.dimens.space4,
                            bottomBand = UntangleTheme.dimens.space4,
                        ),
                    contentPadding = PaddingValues(
                        start = UntangleTheme.dimens.gutter,
                        end = UntangleTheme.dimens.gutter,
                        top = headerHeight + UntangleTheme.dimens.space4,
                        bottom = UntangleTheme.dimens.space2 +
                            if (state.options.isNotEmpty()) optionsPanelHeight else 0.dp,
                    ),
                    // 한 턴 안(연속 AI 버블·버블→카드)은 8dp로 붙고, 턴이 바뀌는 자리만 위 여백을 더해
                    // 24dp가 된다 — LazyColumn 간격은 균일해서 차이는 항목 패딩이 만든다.
                    verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
                ) {
                    if (state.bundleReopenVisible) {
                        item(key = "bundle_reopen") {
                            BundleReopenLink(
                                count = state.activeBundle?.questions?.size ?: 0,
                                onClick = { onIntent(ChatContract.Intent.ChangeBundlePanel(BundlePanel.OPEN)) },
                                enabled = state.voiceBar == null,
                            )
                        }
                    }
                    if (state.splitPickVisible) {
                        item(key = "split_candidates") {
                            TrailingAction {
                                ChoicePillList(labels = state.splitTargets.map { it.title }) { title ->
                                    dismissKeyboard()
                                    val targetId = state.splitTargets.firstOrNull { it.title == title }?.id
                                    onIntent(ChatContract.Intent.SendTurn(splitRequestText(title), targetId = targetId, preset = PRESET_SPLIT_REQUEST, arguments = listOf(title)))
                                }
                            }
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

                if (state.emptyConversation) {
                    ChatGreeting(modifier = Modifier.align(Alignment.Center).padding(top = headerHeight))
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

                // AI 고지(Play·App Store 생성형 AI 정책 C3)는 입력바 밖, 대화 위에 뜬다 — 빈 대화에서는 칩 줄과 겹쳐 띄우지 않는다.
                if (disclosureShown) {
                    Text(
                        text = stringResource(R.string.chat_ai_disclosure),
                        style = UntangleTheme.typography.caption2,
                        color = UntangleTheme.colors.label.neutral,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(
                                start = UntangleTheme.dimens.gutter,
                                end = UntangleTheme.dimens.gutter,
                                bottom = if (state.options.isNotEmpty()) optionsPanelHeight else 0.dp,
                            ),
                    )
                }

                // 목록 위에 겹쳐 두어 대화가 헤더 뒤로 지나간다. 클릭이 없는 자리는 스크롤을 목록에 그대로 넘긴다.
                ChatHeader(
                    state = state,
                    onIntent = onIntent,
                    modifier = Modifier.onSizeChanged { headerHeight = with(density) { it.height.toDp() } },
                )
            }

            // 칩은 대화 목록의 꼬리가 아니라 입력바에 붙은 고정 영역이다 — 목록에 넣으면 꼬리 위치를 따라 떠오른다.
            if (state.emptyConversation) {
                ChatFeatureChips(
                    onChip = { onIntent(ChatContract.Intent.TapChip(it)) },
                    modifier = Modifier.padding(bottom = UntangleTheme.dimens.space4),
                )
            }
            ChatInputStrip(state = state, onIntent = onIntent, onMicClick = onMicClick)
        }
    }

    // 편집 시트는 자체 window라 전사 위에 뜬다. 대상은 아직 기기에 없는 카드 초안이므로
    // 확정값은 Room이 아니라 인텐트로 그 카드에 되돌아간다.
    editingCardId?.let { id ->
        val card = messages.find {
            (it is MessageUiState.SplitCard && it.id == id) || (it is MessageUiState.ProposalCard && it.id == id)
        }
        when (card) {
            is MessageUiState.SplitCard -> SplitCardEditSheet(
                parent = card.parent,
                subtasks = card.subtasks,
                canDeleteExistingSubtasks = card.baseline == null || card.baselineSubtasks != null,
                onConfirm = { parent, subtasks ->
                    onIntent(ChatContract.Intent.EditSplitCard(id, parent, subtasks))
                    editingCardId = null
                },
                onDismiss = { editingCardId = null },
            )
            // 수락이 카드에 없는 하위 작업을 지우므로 기존 단계도 시트에서 지울 수 있다.
            is MessageUiState.ProposalCard -> card.after?.let { after ->
                SplitCardEditSheet(
                    parent = after,
                    subtasks = card.afterSubtasks,
                    canDeleteExistingSubtasks = true,
                    onConfirm = { edited, subtasks ->
                        onIntent(ChatContract.Intent.EditProposal(id, edited, subtasks))
                        editingCardId = null
                    },
                    onDismiss = { editingCardId = null },
                )
            }
            else -> Unit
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

/** AI 고지를 이미 보여줬는가 — 프로세스 스코프라 화면을 다시 만들어도 초기화되지 않는다. */
private var aiDisclosureConsumed = false

/** 위쪽 끝으로 치는 거리(항목 수) — 닿기 조금 전에 불러와 스크롤이 벽에 부딪히지 않게 한다. */
private const val LOAD_MORE_THRESHOLD = 5

// :baselineprofile이 이 문자열을 복제해 채팅 탭 도착을 기다린다.
private const val CHAT_SCREEN_TEST_TAG = "chat_screen"

/** 저장 행은 seq, live 마커는 고정 문자열 — 위로 올려 둔 채 새 행이 붙거나 더 불러와도 보던 항목이 밀리지 않는다. */
private fun ChatContract.State.messageKey(index: Int): Any = sessionHistory.historySeqs.getOrNull(index) ?: "typing"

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
