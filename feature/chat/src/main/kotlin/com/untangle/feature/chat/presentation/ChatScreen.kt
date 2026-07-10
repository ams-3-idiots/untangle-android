package com.untangle.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleReportSheet
import com.untangle.feature.chat.presentation.component.ChatBottomPanel
import com.untangle.feature.chat.presentation.component.ChatCardDetailSheet
import com.untangle.feature.chat.presentation.component.ChatHeader
import com.untangle.feature.chat.presentation.component.ChatInputStrip
import com.untangle.feature.chat.presentation.component.ChatMessageItem
import com.untangle.feature.chat.presentation.component.CommitBar

/**
 * Stateless AI-conversation screen (product spec v1 §4~7). Renders the "AI Co-Planner"
 * header + optional Split context card, the scripted transcript ([ChatContract.State.messages])
 * with the common confirmation UI, an optional pinned 담기 CTA, and the shared input bar —
 * forwarding every user action through [onIntent]. All content is mock (no real AI, no data
 * layer). Stays `internal` (vertical slice).
 *
 * The wireframe supplies only the **visual language** (bubble tone, suggestion-card layout,
 * "✨ 처리 완료" badge, input bar, full-width CTA). Structure/semantics follow the product
 * spec: sheet overlay (no bottom tab bar), cards carry title + estimate only (no
 * date/time), and confirmation = per-card check/제외 + a bottom [담기 (n)] (§0.4).
 *
 * Interactive option pickers are **not** transcript items — they render as a state-derived
 * panel pinned above the input bar: the idle ([ChatMode.None]) greeting title + four
 * neutral mode chips, and the Split target / clarify-answer rows (core:ui UntangleCheckRow
 * inside a tappable card).
 *
 * Screen-only composables (bubbles, panels, cards, typing indicator, CTA bar) live in the
 * sibling `presentation/component/` package (`internal`) — chat-specific and not shared:
 * `ChatHeader.kt` (header), `ChatTranscript.kt` (transcript dispatch + bubbles),
 * `ChatConfirmation.kt` (확정 UI + WhatNow pick), `ChatBottomBar.kt` (pinned panel + input strip).
 * Shared atoms come from core:designsystem; the input bar is core:ui's UntangleInputBar; the
 * transcript model/reducer lives in `ChatMessage.kt`.
 */
@Composable
internal fun ChatScreen(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    // 담기 with 0 cards checked asks for confirmation before discarding the result (no silent
    // dead-end): 삭제하고 닫기 closes the sheet (nothing saved), 취소 returns to editing.
    var showEmptyConfirm by remember { mutableStateOf(false) }

    // Keep the latest message (typing indicator / result) in view as the flow advances.
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    // Split's option rows (target picker / clarify answers) ask the user to pick, not type —
    // drop the keyboard each time a set appears so the three rows aren't hidden behind the
    // IME. Keyed per panel so target→answer counts as a fresh appearance and re-dismisses.
    val optionPanel: String? = when {
        state.mode != ChatMode.Split -> null
        state.splitTarget == null -> "target"
        !state.questionResolved -> "answer"
        else -> null
    }
    LaunchedEffect(optionPanel) {
        if (optionPanel != null) focusManager.clearFocus()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(0.94f)
            .background(UntangleTheme.colors.background.gray)
            .imePadding(),
    ) {
        ChatHeader(
            state = state,
            onReset = { onIntent(ChatContract.Intent.Reset) },
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = UntangleTheme.dimens.gutter, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(count = state.messages.size) { index ->
                ChatMessageItem(message = state.messages[index], state = state, onIntent = onIntent)
            }
        }

        ChatBottomPanel(state = state, onIntent = onIntent)

        if (state.showCommitBar) {
            CommitBar(
                count = state.commitCount,
                onCommit = {
                    if (state.commitCount == 0) {
                        showEmptyConfirm = true
                    } else {
                        onIntent(ChatContract.Intent.Commit)
                    }
                },
            )
        }

        // C3 — always-on AI disclosure caption directly above the input bar (#91).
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

    // Card detail sheet (§0.4 수정, #84 연장) — nested above the Chat overlay sheet (it is its own
    // ModalBottomSheet window). Rendered only while a card's 연필 is active; its edits push into
    // state.cardDrafts and 담기 persists them.
    state.detailCardId?.let { id ->
        state.visibleCards.find { it.id == id }?.let { card ->
            ChatCardDetailSheet(
                card = card,
                draft = state.effectiveDraft(card),
                onUpdate = {
                    onIntent(
                        ChatContract.Intent.UpdateCardDraft(
                            id = card.id,
                            title = it.title,
                            memo = it.memo,
                            importance = it.importance,
                            minutes = it.minutes,
                        ),
                    )
                },
                onDismiss = { onIntent(ChatContract.Intent.CloseCardDetail) },
            )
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

    if (showEmptyConfirm) {
        val colors = UntangleTheme.colors
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            containerColor = colors.background.basic,
            title = {
                Text(
                    text = "담을 항목이 없어요",
                    style = UntangleTheme.typography.title3,
                    color = colors.label.strong,
                )
            },
            text = {
                Text(
                    text = "모두 삭제하고 닫을까요?",
                    style = UntangleTheme.typography.body2,
                    color = colors.label.neutral,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showEmptyConfirm = false
                    onIntent(ChatContract.Intent.Close)
                }) {
                    Text(text = "삭제하고 닫기", color = colors.priorityHigh.strong)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) {
                    Text(text = "취소", color = colors.label.strong)
                }
            },
        )
    }
}

/**
 * Report-reason labels for the report modal (#91), **index-aligned** with the declaration order of
 * [com.untangle.feature.chat.domain.model.ReportType]
 * (`HARMFUL_CONTENT, INACCURATE, INCOMPLETE, UI_BUG, OTHER`): the picked index round-trips through
 * `ReportType.entries[typeIndex]` in [ChatViewModel]. Keep the two in lock-step.
 */
internal val REPORT_TYPE_OPTIONS: List<String> = listOf(
    "유해하거나 불쾌한 콘텐츠", // HARMFUL_CONTENT
    "사실과 다른 정보", // INACCURATE
    "불완전한 응답", // INCOMPLETE
    "UI 버그", // UI_BUG
    "기타", // OTHER
)

/** The report modal's data-transfer notice (#91) — shown above the submit button. */
private const val REPORT_NOTICE =
    "제출 시 신고 내용과 이 대화 내용이 Untangle 서버로 전송되어 서비스 개선과 안전을 위해 검토됩니다."
