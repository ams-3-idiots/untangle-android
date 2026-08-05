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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.component.ChatCardDetailSheet
import com.untangle.feature.chat.presentation.component.ChatInputStrip
import com.untangle.feature.chat.presentation.component.ChatMessageItem
import com.untangle.feature.chat.presentation.component.ChatStepEditSheet
import com.untangle.feature.chat.presentation.component.SplitOptionsPanel

/**
 * Stateless AI-conversation screen — 대화 위에 크롬이 없다(닫기는 app 시트의 스와이프/스크림, Split
 * 대상은 AI 질문이 전달). 화면 전용 컴포저블은 `presentation/component/`, transcript 모델/리듀서는
 * `ChatMessage.kt`.
 *
 * **Height & insets.** 시트 높이는 **열릴 때 한 번 잰** 가용 높이의 [SHEET_HEIGHT_FRACTION] — 얼린
 * 값이다. 실패 모드 둘이 이 형태를 만들었다: host 높이를 다 채우면 화면 전체를 덮어 "뒤에 홈이
 * 있다"는 오버레이 신호가 죽고, `fillMaxHeight(fraction)`은 키보드 애니메이션 매 프레임 재측정돼
 * 시트 드래그 앵커가 제스처 중 재산정 — 화면이 떨리다 그대로 Hidden으로 미끄러졌다. 얼린 높이는
 * 키보드에 따라 움직이지 않으므로 앵커도 움직이지 않는다. IME 인셋은 **정확히 한 곳**(콘텐츠
 * [Column]의 `imePadding()`)만 소유한다 — `ChatSheet`의 시트 로컬 스낵바는 같은 키보드 조정 영역
 * 안이라 자기 것을 걸지 않는다.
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
    // 새로 만든다 — 컴포지션당 한 번만 읽어 지역 변수로 쓴다.
    val messages = state.messages
    val imeVisible = WindowInsets.isImeVisible

    // 최신 대화 유지 — 자동 스크롤 트리거는 정확히 둘이다.
    //  (a) 마지막 턴이 바뀔 때 — 개수만 보면 타이핑→결과처럼 **개수가 같은 교체**를 놓친다. 질문
    //      턴은 선택지 패널이 함께 나타나 리스트 영역이 줄어들므로, 놓치면 방금 온 응답이 패널
    //      아래 잘린 채 남는다.
    val lastMessage = messages.lastOrNull()
    LaunchedEffect(messages.size, lastMessage) {
        listState.animateScrollToEnd(messages.size)
    }
    //  (b) 키보드가 **올라올** 때 — 보이는 영역이 줄어 마지막 턴이 가려진다. 내려갈 때는 스크롤하지
    //      않는다: 스크롤백을 읽다가 키보드만 닫았는데 대화가 맨 아래로 튀는 것은 사용자가 요청한
    //      동작이 아니다(두 트리거를 한 effect에 묶으면 false 전이에도 함께 발화한다).
    LaunchedEffect(imeVisible) {
        if (imeVisible) listState.animateScrollToEnd(messages.size)
    }

    // ⚠️ 포커스·키보드 핸들은 **시트 콘텐츠 안에서** 읽는다 — 챗은 자체 window(`ModalBottomSheet`)라
    // 바깥 컴포지션에서 읽은 핸들은 메인 window를 가리켜 IME를 내리지 못한다. 순서도 `hide()` →
    // `clearFocus(force = true)`(hide는 현재 입력 세션에 위임하므로 포커스를 먼저 풀면 no-op).
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }

    // 선택지 패널이 뜨는 순간 키보드를 내린다 — 패널과 키보드가 함께 하단을 차지하면 방금 온 질문이
    // 그 위로 밀려 잘린다. 사라질 때 포커스를 **되돌리지는 않는다**: 필드를 다시 탭하면 그대로
    // 올라오고, 선택지와 자유 입력은 계속 병행 수단이다.
    val hasSplitOptions = state.splitOptions.isNotEmpty()
    LaunchedEffect(hasSplitOptions) {
        if (hasSplitOptions) dismissKeyboard()
    }

    // 시트 높이 — 기준값을 **첫 컴포지션의 가용 높이로 얼린다**(KDoc "Height & insets"): 챗은 항상
    // 키보드가 내려간 상태로 열리므로 이 값이 곧 "키보드 없는 전체 높이"다. 창 크기·상태바 인셋을
    // 직접 계산하는 방식은 시트가 자기 window를 갖는 탓에 값이 기대와 달라 쓰지 않는다.
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val sheetHeight = remember { maxHeight * SHEET_HEIGHT_FRACTION }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .background(UntangleTheme.colors.background.gray)
                // 이 화면의 **유일한** IME 인셋 소유 지점(ChatSheet 스낵바는 별도 적용 안 함).
                .imePadding(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    // 리스트 드래그가 시트를 끌어내려 닫지 않게 — [rememberTranscriptDragGuard] 참조.
                    .nestedScroll(rememberTranscriptDragGuard(listState)),
                contentPadding = PaddingValues(
                    start = UntangleTheme.dimens.gutter,
                    end = UntangleTheme.dimens.gutter,
                    // 첫 AI 턴(탱글이 아바타)이 시트 핸들에 붙어 보이지 않도록 시작 지점만 띄운다.
                    top = 20.dp,
                    bottom = 8.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(count = messages.size) { index ->
                    ChatMessageItem(message = messages[index], state = state, onIntent = onIntent)
                }
            }

            // Split 질문 턴의 응답 선택지 — 액션 표면이라 AI 고지와 달리 키보드가 올라와도 숨기지
            // 않는다(자유 입력과 병행하는 답변 수단).
            if (hasSplitOptions) {
                SplitOptionsPanel(
                    options = state.splitOptions,
                    // 탭 = 즉시 전송이라 키보드가 떠 있을 이유가 사라진다(답을 골랐는데 필드가 계속
                    // 열려 있으면 다음 응답이 키보드 뒤로 들어간다).
                    onSelect = {
                        dismissKeyboard()
                        onIntent(ChatContract.Intent.Send(it))
                    },
                )
            }

            // AI 고지 캡션(Play·App Store 생성형 AI 정책 C3). 상시 노출이 원칙이나 예외 둘 — **입력 중
            // (키보드 노출)**과 **선택지 패널이 떠 있는 동안**은 숨긴다: 둘 다 하단이 응답 수단으로
            // 붐비는 순간이라 고지까지 쌓이면 대화가 보일 공간이 밀려난다. 그 순간이 지나면 즉시
            // 복귀하므로 대화를 읽는 모든 순간에는 고지가 함께 보인다.
            if (!imeVisible && state.splitOptions.isEmpty()) {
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

    // 카드 편집 시트 — 챗 오버레이 위 nested 자체 window. Split 단계는 제목만([ChatStepEditSheet]),
    // BrainDump/QuickAdd는 풀 편집([ChatCardDetailSheet]).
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

    // 신고 모달 — 챗 오버레이 위 nested 자체 window. 셸이 유형/세부 draft를 소유하고 제출·dismiss는
    // 인텐트로 되돌린다(시트가 스스로 닫지 않는다). title은 settings의 "피드백 보내기"와 구분.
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

/**
 * 시트가 차지하는 세로 비율(기준 = 열릴 때 한 번 잰 가용 높이). 나머지가 위쪽 스크림으로 남아야
 * "뒤에 홈이 있다"는 오버레이 신호가 산다(화면 끝까지 닿으면 바텀시트를 쓰는 이유가 사라진다).
 */
private const val SHEET_HEIGHT_FRACTION = 0.9f

/**
 * 마지막 턴으로 스크롤 — 목표는 **마지막 아이템 자체**뿐. 콘텐츠 끝 clamp를 노려 큰 `scrollOffset`
 * 을 넘기면 도달 불가 지점을 향한 애니메이션이 사용자 스크롤과 맞물려 실기기에서 화면이 떨린다.
 */
private suspend fun LazyListState.animateScrollToEnd(messageCount: Int) {
    if (messageCount == 0) return
    animateScrollToItem(index = messageCount - 1)
}

/**
 * Transcript ↔ 시트 드래그 핸드오프 가드. `LazyColumn`은 소비 못 한 잔여 delta를 부모(앱 소유
 * `ModalBottomSheet`)로 넘기는 게 기본이라, 대화 중간에서 아래로 끌다 리스트가 맨 위에 닿는 순간
 * 시트가 닫히고 리스트 끝에선 잔여 delta에 시트가 떨렸다. 규칙 둘: **제스처 시작 시점**에 리스트가
 * 위로 더 스크롤될 수 있었다면(`canScrollBackward`) 그 제스처가 끝날 때까지(플링 포함) 잔여
 * delta·속도를 전부 소비한다(시트 불동) / **리스트 최상단에서 새로 시작한** 제스처의 아래 방향
 * 잔여만 시트로 넘긴다 = "맨 위에서 한 번 더 당기면 닫힘"(이때도 위 방향 잔여는 소비해 떨림 제거).
 * 판정은 제스처당 한 번, 드래그+플링이 끝나는 지점에서 해제한다.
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
                // 판정은 제스처의 첫 스크롤 이벤트에서 한 번만 하고 source 종류를 따지지 않는다 —
                // 드래그 식별 상수(`UserInput`)가 런타임 값과 어긋나면 판정이 통째로 건너뛰어져
                // 모든 제스처가 시트로 넘어간다(= 맨 위에 닿는 순간 시트가 닫히는 실패 모드).
                // 뒤따르는 플링(SideEffect)도 같은 제스처의 연장이라 판정을 이어받는다.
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
                // 시트로 넘기는 유일한 경우: 최상단에서 새로 시작한 제스처의 아래 방향 잔여(그 순간
                // 정말 최상단인지 한 번 더 확인). 그 외는 삼켜 시트가 반응하지 않게 한다.
                val handOffToSheet = startedScrollable == false &&
                    available.y > 0f &&
                    !listState.canScrollBackward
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
 * Report-reason labels — [com.untangle.feature.chat.domain.model.ReportType] 선언 순서와 **인덱스
 * 정렬**(`ReportType.entries[typeIndex]`로 왕복). 둘을 lock-step으로 유지할 것. 리스트 조립이
 * 코드에 남아야 그 순서 계약이 보인다(string-array로 옮기면 xml에 숨는다).
 */
@Composable
private fun reportTypeOptions(): List<String> = listOf(
    stringResource(R.string.chat_report_type_inaccurate), // INACCURATE
    stringResource(R.string.chat_report_type_incomplete_response), // INCOMPLETE_RESPONSE
    stringResource(R.string.chat_report_type_content_report), // CONTENT_REPORT
    stringResource(R.string.chat_report_type_other), // OTHER
)
