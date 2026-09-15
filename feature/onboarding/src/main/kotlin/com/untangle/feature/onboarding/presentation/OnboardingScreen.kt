package com.untangle.feature.onboarding.presentation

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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.feature.onboarding.R
import com.untangle.feature.onboarding.presentation.component.OnboardingInputStrip
import com.untangle.feature.onboarding.presentation.component.OnboardingMessageItem
import com.untangle.feature.onboarding.presentation.component.SplitOptionsPanel
import com.untangle.feature.onboarding.presentation.contract.OnboardingContract
import com.untangle.feature.onboarding.presentation.contract.constants.ONBOARDING_PICKS
import com.untangle.feature.onboarding.presentation.contract.constants.splitRequestText
import com.untangle.feature.onboarding.presentation.contract.state.MessageUiState

@Composable
internal fun OnboardingScreen(
    state: OnboardingContract.State,
    onIntent: (OnboardingContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val messages = state.messages
    var disclosureConsumed by remember { mutableStateOf(aiDisclosureConsumed) }
    // 선택지가 떠 있는 동안은 고지를 띄우지 않는다 — 둘이 입력바 위 같은 자리를 차지한다.
    val disclosureVisible = !state.picksVisible && !disclosureConsumed

    // 꼬리가 **다른 항목**이 될 때만 끝으로 내린다 — 개수로 보면 타이핑→결과처럼 개수가 같은 교체를 놓쳐
    // 선택지와 함께 온 응답이 잘린 채 남는다. 뒤집힌 리스트에서 대화의 끝은 0이다.
    val tailKey = messages.lastIndex.takeIf { it >= 0 }?.let { state.messageKey(it, messages[it]) }
    LaunchedEffect(tailKey) {
        listState.scrollToItem(0)
    }

    // 시트는 자체 window라 바깥 컴포지션의 핸들은 메인 window를 가리켜 IME를 내리지 못한다 — 여기서 읽고,
    // `hide()` → `clearFocus` 순서다.
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }

    // 높이는 열릴 때 잰 값으로 얼린다 — live fraction이면 키보드 애니메이션마다 드래그 앵커가 재산정돼 시트가
    // Hidden으로 미끄러진다. `WindowInsets.ime`는 시트가 인셋을 소비해도 실제 키보드 높이를 준다.
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            // Initial 패스에서 관찰만 하고 소비하지 않아야 탭·스크롤·입력이 그 이벤트를 그대로 받는다.
            // 고지가 보인 뒤의 입력만 센다 — 선택지를 고른 탭이 막 뜬 고지를 곧바로 지우지 않게.
            .pointerInput(disclosureVisible) {
                if (!disclosureVisible) return@pointerInput
                awaitPointerEventScope { awaitPointerEvent(PointerEventPass.Initial) }
                disclosureConsumed = true
                aiDisclosureConsumed = true
            },
    ) {
        val density = LocalDensity.current
        val imeBottom = with(density) { WindowInsets.ime.getBottom(density).toDp() }
        val nonImeBottom = with(density) {
            WindowInsets.systemBars.union(WindowInsets.displayCutout).getBottom(density).toDp()
        }
        // 초기값을 여기서 잡아야 첫 프레임이 0 높이로 찌그러지지 않는다. 갱신만 effect인 것은
        // `BoxWithConstraints`가 SubcomposeLayout이라 측정 중에 상태를 쓸 수 없어서다.
        var baseHeight by remember {
            mutableStateOf(resolveSheetBaseHeight(maxHeight, imeBottom, nonImeBottom))
        }
        LaunchedEffect(maxHeight, imeBottom, nonImeBottom) {
            baseHeight = resolveSheetBaseHeight(maxHeight, imeBottom, nonImeBottom, baseHeight)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(resolveSheetContentHeight(maxHeight, baseHeight))
                .background(UntangleTheme.colors.background.gray)
                // IME 인셋 소유는 이 Column 한 곳이다.
                .imePadding(),
        ) {
            val panelVisible = state.picksVisible || (state.options.isNotEmpty() && state.inputEnabled)
            // AI 고지는 입력바 바로 위에 떠 있으므로 그 바로 위 요소(선택지 패널, 없으면 리스트)가 한 줄을 비켜 준다.
            val disclosureSpace = if (disclosureVisible) DISCLOSURE_FLOAT_OFFSET else 0.dp
            // 아래 고정 리스트라 항목을 역순으로 공급해야 시간 순서가 위→아래로 읽힌다.
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(
                    start = UntangleTheme.dimens.gutter,
                    end = UntangleTheme.dimens.gutter,
                    top = UntangleTheme.dimens.gutter,
                    bottom = if (panelVisible) 8.dp else 8.dp + disclosureSpace,
                ),
                verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
            ) {
                items(
                    count = messages.size,
                    key = { reverseIndex ->
                        val index = messages.lastIndex - reverseIndex
                        state.messageKey(index, messages[index])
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
                        OnboardingMessageItem(
                            message = message,
                            previous = previous,
                            // 카드는 tasks 턴의 답 — 피드백은 바로 앞 결과 버블의 턴 스코프 id에 붙는다.
                            turnId = if (message is MessageUiState.DumpCard || message is MessageUiState.SplitCard) {
                                messages.subList(0, index).filterIsInstance<MessageUiState.Ai>().lastOrNull()?.id
                            } else {
                                null
                            },
                            state = state,
                            onIntent = onIntent,
                        )
                    }
                }
            }

            if (state.picksVisible) {
                SplitOptionsPanel(options = ONBOARDING_PICKS, bottomSpace = disclosureSpace) { pick ->
                    dismissKeyboard()
                    onIntent(OnboardingContract.Intent.SendTurn(splitRequestText(pick)))
                }
            }

            // 완주 뒤엔 AI 턴을 더 보내지 않는다 — 작별 인사 뒤에 답이 붙으면 완주 문구가 파묻힌다.
            if (state.options.isNotEmpty() && state.inputEnabled) {
                SplitOptionsPanel(options = state.options, bottomSpace = disclosureSpace) { option ->
                    dismissKeyboard()
                    onIntent(OnboardingContract.Intent.SendTurn(option))
                }
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                OnboardingInputStrip(state = state, onIntent = onIntent)
                // Play·App Store 생성형 AI 정책(C3) 고지 — 레이아웃 높이를 뺏지 않는 floating 라벨이다.
                if (disclosureVisible) {
                    Text(
                        text = stringResource(R.string.onboarding_ai_disclosure),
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
    }

    if (state.reportTargetId != null) {
        UntangleReportSheet(
            title = stringResource(R.string.onboarding_report_sheet_title),
            typeOptions = reportTypeOptions(),
            notice = stringResource(R.string.onboarding_report_notice),
            onSubmit = { typeIndex, detailText ->
                onIntent(OnboardingContract.Intent.SubmitReport(typeIndex, detailText))
            },
            onDismissRequest = { onIntent(OnboardingContract.Intent.DismissReport) },
        )
    }
}

private const val SHEET_HEIGHT_FRACTION = 0.9f

private val DISCLOSURE_FLOAT_OFFSET = 20.dp

/**
 * 프로세스 수명 동안 첫 상호작용 전까지만 고지한다 — 화면 top-level이어야 시트를 다시 열어도 되살아나지
 * 않는다. 대화를 시작한 뒤에도 남으면 그 자리를 계속 뺏는다.
 */
private var aiDisclosureConsumed = false

/** 히스토리는 append·제자리 교체만 해야 인덱스가 안정 키로 남는다. */
private fun OnboardingContract.State.messageKey(index: Int, message: MessageUiState): Any = when {
    index < history.size -> index
    message == MessageUiState.HomeCta -> "home_cta"
    else -> "typing"
}

private fun MessageUiState.startsTurnGroup(previous: MessageUiState?): Boolean = when (this) {
    is MessageUiState.Ai -> previous !is MessageUiState.Ai
    is MessageUiState.User, MessageUiState.Typing -> true
    else -> false
}

/**
 * 시트 콘텐츠 인셋 `safeDrawing`은 `union(systemBars, ime, displayCutout)`의 `maxOf`라 키보드는 하단 인셋에
 * 더해지지 않고 [nonImeBottom]을 **대체**한다 — IME 전체를 되더하면 내비게이션 바 높이만큼 과대평가된다.
 * IME 애니메이션 중간 프레임은 측정과 인셋이 어긋나 [previous]와의 최대값으로 수렴시킨다.
 */
private fun resolveSheetBaseHeight(
    measured: Dp,
    imeBottom: Dp,
    nonImeBottom: Dp,
    previous: Dp = 0.dp,
): Dp = maxOf(measured + (imeBottom - nonImeBottom).coerceAtLeast(0.dp), previous)

/**
 * 얼린 [base]의 90%를 쓰되 [measured]에 남기는 윗여백은 항상 같다 — 콘텐츠가 가용 높이를 다 쓰면 M3가
 * Expanded 앵커를 0으로 잡아 상단 라운드가 상태바 뒤로 사라지고, 여백이 프레임마다 같아야 드래그 앵커가
 * 키보드 애니메이션 내내 움직이지 않는다.
 */
private fun resolveSheetContentHeight(measured: Dp, base: Dp): Dp =
    (measured - base * (1f - SHEET_HEIGHT_FRACTION)).coerceAtLeast(0.dp)

/** `ReportType` 선언 순서와 인덱스 정렬이다 — 어긋나면 다른 유형으로 접수된다. */
@Composable
private fun reportTypeOptions(): List<String> = listOf(
    stringResource(R.string.onboarding_report_type_inaccurate),
    stringResource(R.string.onboarding_report_type_incomplete_response),
    stringResource(R.string.onboarding_report_type_content_report),
    stringResource(R.string.onboarding_report_type_other),
)
