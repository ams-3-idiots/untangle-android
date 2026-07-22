package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.feature.chat.presentation.component.ChatCardDetailSheet
import com.untangle.feature.chat.presentation.component.ChatInputStrip
import com.untangle.feature.chat.presentation.component.ChatMessageItem
import com.untangle.feature.chat.presentation.component.ChatResetButton
import com.untangle.feature.chat.presentation.component.ChatStepEditSheet

/**
 * Stateless AI-conversation screen (product spec v1 §4~7 · Figma 정본 [Chat] flows). The top is a
 * chat conversation, not a titled header: the greeting (avatar + bubble + inline mode chips) is the
 * leading turn of the append-only transcript ([ChatContract.State.messages] = frozen history + the
 * live segment, #9) — each mode's result confirmation card is nested in the transcript (QuickAdd
 * card / BrainDump rows / Split steps, with its 저장 CTA inside the card), and the shared input bar
 * sits below. A 처음으로 reset ([ChatResetButton]) is a **fixed floating** button overlaid at the
 * top-left when a mode is active — it reserves no header row and never covers the transcript as a
 * sticky bar (#117 후속); there is no close (X) — the app-owned sheet is dismissed by swipe/scrim, and
 * no pinned "쪼갤 항목" card (the Split target is conveyed by the AI's question). The AI conversation
 * is a **real backend** one (#120) — only the fixed framing copy is client-owned static text; 저장/담기
 * persists real todos, and the Figma 정본 keeps the conversation open
 * after saving (in-conversation 저장했어요 + "더 필요한 일이 있으신가요?" + re-pick chips), so there is no
 * snackbar/dismiss on save. Stays `internal` (vertical slice).
 *
 * Screen-only composables (bubbles, mode chips, feedback row, result cards, picker, typing
 * indicator, CTA, input strip, edit sheets) live in the sibling `presentation/component/` package
 * (`internal`). Shared atoms come from core:designsystem; the input bar is core:ui's UntangleInputBar;
 * the transcript model/reducer lives in `ChatMessage.kt`.
 */
@Composable
internal fun ChatScreen(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()

    // Keep the latest message (typing / result) in view as the flow advances. The greeting is now
    // the leading item of `messages` (history), so message i is LazyColumn item i — scroll to the
    // last message's index.
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    // 처음으로 reset is a FIXED floating button overlaid at the top-right (see below), so it reserves
    // no header row; when it is shown the transcript reserves matching top padding so its first turn
    // isn't hidden under the button (the list still scrolls freely beneath it, #117 후속).
    // 온보딩(#131)엔 노출하지 않는다 — 스킵 불가 플로우라 "처음으로" 되돌리는 탈출 어포던스가
    // 맞지 않고, 디자인 정본 온보딩 프레임에도 없다.
    val resetShown = state.mode != ChatMode.None && !state.onboarding
    Box(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(0.94f)
            .background(UntangleTheme.colors.background.gray)
            .imePadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(
                    start = UntangleTheme.dimens.gutter,
                    end = UntangleTheme.dimens.gutter,
                    top = if (resetShown) 56.dp else 8.dp,
                    bottom = 8.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // The greeting (Ai + mode chips) is the leading history turn (#9); the whole transcript
                // — history + the live segment — renders as one list.
                items(count = state.messages.size) { index ->
                    ChatMessageItem(message = state.messages[index], state = state, onIntent = onIntent)
                }
            }

            // C3 — always-on AI disclosure caption directly above the input bar (#91). The 저장 CTA and
            // the 0-card discard dialog live inside the in-transcript confirmation card (#100), not here.
            Text(
                text = "Untangle은 AI이며 실수할 수 있습니다",
                style = UntangleTheme.typography.caption2,
                color = UntangleTheme.colors.label.neutral,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = UntangleTheme.dimens.gutter, vertical = UntangleTheme.dimens.space1),
            )

            ChatInputStrip(state = state, onIntent = onIntent)
        }

        // 처음으로 reset — fixed floating button, top-left, shown only when a mode is active. Overlaid
        // (not a layout header row) so it never covers the transcript as a sticky bar (#117 후속).
        if (resetShown) {
            ChatResetButton(
                onReset = { onIntent(ChatContract.Intent.Reset) },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 8.dp, start = UntangleTheme.dimens.gutter),
            )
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
