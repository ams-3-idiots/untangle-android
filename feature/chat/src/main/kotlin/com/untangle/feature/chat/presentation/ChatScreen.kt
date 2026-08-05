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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.feature.chat.presentation.component.ChatCardDetailSheet
import com.untangle.feature.chat.presentation.component.ChatInputStrip
import com.untangle.feature.chat.presentation.component.ChatMessageItem
import com.untangle.feature.chat.presentation.component.ChatStepEditSheet
import com.untangle.feature.chat.presentation.component.SplitOptionsPanel

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatScreen(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // `messages`는 파생 getter라 읽을 때마다 리스트를 새로 만든다 — 컴포지션당 한 번만 읽는다.
    val messages = state.messages
    val imeVisible = WindowInsets.isImeVisible

    // 마지막 턴도 키에 넣는다 — 개수만 보면 타이핑→결과처럼 개수가 같은 교체를 놓치고, 그 순간
    // 선택지 패널이 리스트 영역을 줄여 방금 온 응답이 잘린 채 남는다.
    val lastMessage = messages.lastOrNull()
    LaunchedEffect(messages.size, lastMessage) {
        listState.animateScrollToEnd(messages.size)
    }
    // 키보드가 **올라올** 때만. 내려갈 때 스크롤하면 스크롤백을 읽다 키보드만 닫은 사용자를 맨
    // 아래로 튕긴다(위 effect에 합치면 false 전이에도 함께 발화한다).
    LaunchedEffect(imeVisible) {
        if (imeVisible) listState.animateScrollToEnd(messages.size)
    }

    // 핸들은 **시트 콘텐츠 안에서** 읽어야 한다 — 챗은 자체 window라 바깥에서 읽은 핸들은 메인
    // window를 가리켜 IME를 내리지 못한다. 순서도 `hide()` → `clearFocus`(hide는 현재 입력 세션에
    // 위임하므로 포커스를 먼저 풀면 no-op).
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }

    // 패널이 뜨는 순간만 내린다 — 패널과 키보드가 함께 하단을 차지하면 방금 온 질문이 밀려 잘린다.
    // 사라질 때 포커스를 되돌리지는 않는다(자유 입력은 계속 병행 수단이다).
    val hasSplitOptions = state.splitOptions.isNotEmpty()
    LaunchedEffect(hasSplitOptions) {
        if (hasSplitOptions) dismissKeyboard()
    }

    // 높이 기준값은 첫 컴포지션에서 **얼린다**. `fillMaxHeight(fraction)`은 키보드 애니메이션 매
    // 프레임 재측정돼 시트 드래그 앵커가 제스처 도중 재산정되고, 화면이 떨리다 그대로 Hidden으로
    // 미끄러졌다(실기기 실측). 챗은 항상 키보드가 내려간 상태로 열려 이 값이 곧 전체 높이다.
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val sheetHeight = remember { maxHeight * SHEET_HEIGHT_FRACTION }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .background(UntangleTheme.colors.background.gray)
                // 이 시트 window의 **유일한** IME 인셋 소유 지점(ChatSheet 스낵바는 걸지 않는다).
                .imePadding(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .nestedScroll(rememberTranscriptDragGuard(listState)),
                contentPadding = PaddingValues(
                    start = UntangleTheme.dimens.gutter,
                    end = UntangleTheme.dimens.gutter,
                    top = 20.dp,
                    bottom = 8.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(count = messages.size) { index ->
                    ChatMessageItem(message = messages[index], state = state, onIntent = onIntent)
                }
            }

            // 액션 표면이라 아래 AI 고지와 달리 키보드가 올라와도 숨기지 않는다.
            if (hasSplitOptions) {
                SplitOptionsPanel(
                    options = state.splitOptions,
                    onSelect = {
                        dismissKeyboard()
                        onIntent(ChatContract.Intent.Send(it))
                    },
                )
            }

            // Play·App Store 생성형 AI 정책(C3)상 **상시 노출이 원칙**이고, 숨기는 예외는 이 둘뿐 —
            // 키보드 노출 중과 선택지 패널이 뜬 동안(하단이 응답 수단으로 붐비는 순간). 그 순간이
            // 지나면 즉시 복귀하므로 대화를 읽는 모든 순간에는 고지가 함께 보인다.
            if (!imeVisible && state.splitOptions.isEmpty()) {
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

/** 1.0이 아닌 이유 — 위쪽 스크림이 남아야 "뒤에 홈이 있다"는 오버레이 신호가 산다. */
private const val SHEET_HEIGHT_FRACTION = 0.9f

/**
 * 목표는 마지막 아이템 자체뿐 — 콘텐츠 끝 clamp를 노려 큰 `scrollOffset`을 넘기면 도달 불가 지점을
 * 향한 애니메이션이 사용자 스크롤과 맞물려 실기기에서 화면이 떨린다.
 */
private suspend fun LazyListState.animateScrollToEnd(messageCount: Int) {
    if (messageCount == 0) return
    animateScrollToItem(index = messageCount - 1)
}

/**
 * `LazyColumn`은 소비 못 한 잔여 delta를 부모(앱 소유 `ModalBottomSheet`)로 넘기는 게 기본이라,
 * 대화 중간에서 아래로 끌다 리스트가 맨 위에 닿는 순간 시트가 닫히고 리스트 끝에선 잔여 delta에
 * 시트가 떨렸다. 규칙 둘 — **제스처 시작 시점**에 위로 더 스크롤될 수 있었다면 그 제스처가
 * 끝날 때까지(플링 포함) 잔여를 전부 소비한다 / **최상단에서 새로 시작한** 제스처의 아래 방향
 * 잔여만 시트로 넘긴다(= 맨 위에서 한 번 더 당기면 닫힘).
 */
@Composable
private fun rememberTranscriptDragGuard(listState: LazyListState): NestedScrollConnection =
    remember(listState) {
        object : NestedScrollConnection {

            /** `null` = 이번 제스처는 아직 판정 전. */
            private var startedScrollable: Boolean? = null

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // 판정은 첫 스크롤 이벤트에서 한 번, source 종류는 따지지 않는다 — 드래그 식별
                // 상수(`UserInput`)가 런타임 값과 어긋나면 판정이 통째로 건너뛰어져 모든 제스처가
                // 시트로 넘어간다(= 맨 위에 닿는 순간 시트가 닫히는 실패 모드). 뒤따르는 플링도
                // 같은 제스처의 연장이라 판정을 이어받는다.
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
                // 제스처 시작 판정에 더해 **그 순간에도** 최상단인지 다시 확인한다.
                val handOffToSheet = startedScrollable == false &&
                    available.y > 0f &&
                    !listState.canScrollBackward
                return if (handOffToSheet) Offset.Zero else available
            }

            override suspend fun onPreFling(available: Velocity): Velocity = Velocity.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val guarded = startedScrollable != false
                // 드래그 + 이어지는 플링이 여기서 끝난다 — 다음 제스처는 새로 판정한다.
                startedScrollable = null
                // 가드 제스처면 남은 속도까지 삼켜 시트가 플링으로 닫히지 않게 한다.
                return if (guarded) available else Velocity.Zero
            }
        }
    }

/**
 * `ReportType` 선언 순서와 **인덱스 정렬**(`entries[typeIndex]`로 왕복) — 둘을 lock-step으로 유지할 것.
 */
internal val REPORT_TYPE_OPTIONS: List<String> = listOf(
    "부정확", // INACCURATE
    "불완전한 응답", // INCOMPLETE_RESPONSE
    "콘텐츠 신고", // CONTENT_REPORT
    "기타", // OTHER
)

private const val REPORT_NOTICE =
    "제출 시 신고 내용과 이 대화 내용이 Untangle 서버로 전송되어 서비스 개선과 안전을 위해 검토됩니다."
