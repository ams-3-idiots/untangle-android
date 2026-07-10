package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleCheckRow
import com.untangle.core.ui.component.UntangleEmptyState
import com.untangle.core.ui.component.UntangleInputBar
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatMode
import com.untangle.feature.chat.presentation.SPLIT_ANSWERS

/* --------------------------------------------------------------------------------------
 * Pinned bottom panel (above the input bar) — Split option rows — plus the input strip.
 * Screen-only composables for the Chat overlay (presentation/component, TEA-296 · #75).
 * The entry greeting + mode chips are no longer a pinned panel: they are the transcript's
 * first AI turn (`GreetingTurn`, ChatTranscript.kt, #100).
 * ------------------------------------------------------------------------------------ */

/**
 * State-derived panel pinned between the transcript and the input bar. Design: the Split
 * pickers stack above the input bar instead of living inside the conversation. Two Split
 * phases render a panel; every other phase renders nothing:
 * - Split before a target → the real active-todo check rows (§5 (a), `state.splitCandidates`).
 * - Split before the clarify answer → [SPLIT_ANSWERS] check rows + [건너뛰기] (§5 skippable).
 */
@Composable
internal fun ChatBottomPanel(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    when {
        state.mode == ChatMode.Split && state.splitTarget == null -> SplitTargetPanel(state, onIntent)
        state.mode == ChatMode.Split && state.splitTarget != null && !state.questionResolved ->
            SplitAnswerPanel(onIntent)
        else -> Unit
    }
}

/**
 * Split target rows (§5 (a)) — the **real active todos** (`state.splitCandidates`), one tap/check
 * selects the target (its id becomes the commit parentId). When there are none, a caption guides
 * the user to add a todo first.
 */
@Composable
internal fun SplitTargetPanel(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.splitCandidates.isEmpty()) {
            UntangleEmptyState(
                icon = UntangleIcons.Scissors,
                title = "쪼갤 할 일이 없어요",
                description = "먼저 할 일을 추가하면 여기서 잘게 쪼갤 수 있어요",
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            state.splitCandidates.forEach { candidate ->
                OptionCheckRow(
                    text = candidate.title,
                    onSelect = { onIntent(ChatContract.Intent.PickSplitTarget(candidate)) },
                )
            }
        }
    }
}

/** Split clarify-answer rows + [건너뛰기] (§5 skippable). */
@Composable
internal fun SplitAnswerPanel(onIntent: (ChatContract.Intent) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SPLIT_ANSWERS.forEach { answer ->
            OptionCheckRow(
                text = answer,
                onSelect = { onIntent(ChatContract.Intent.AnswerQuestion(answer)) },
            )
        }
        UntangleButton(
            text = "건너뛰기",
            onClick = { onIntent(ChatContract.Intent.SkipQuestion) },
            style = UntangleButtonStyle.Text,
            role = UntangleButtonRole.Assistive,
            size = UntangleButtonSize.Small,
        )
    }
}

/**
 * One full-width option row: a white rounded ([UntangleTheme.shapes.lg]) card holding a
 * core:ui [UntangleCheckRow]. Selection is single-shot (the flow advances immediately),
 * so `checked` is always false; both the whole card and the checkbox fire [onSelect].
 */
@Composable
internal fun OptionCheckRow(text: String, onSelect: () -> Unit) {
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onSelect,
        shape = UntangleTheme.shapes.lg,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        UntangleCheckRow(
            text = text,
            checked = false,
            onToggle = onSelect,
        )
    }
}

/* --------------------------------------------------------------------------------------
 * Input bar (core:ui UntangleInputBar wrapped in a white strip with a top hairline)
 * ------------------------------------------------------------------------------------ */

@Composable
internal fun ChatInputStrip(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val hairline = UntangleTheme.dimens.hairline
    UntangleInputBar(
        onSend = { onIntent(ChatContract.Intent.Send(it)) },
        placeholder = placeholderFor(state),
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background.basic)
            .drawBehind {
                drawLine(
                    color = colors.border,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = hairline.toPx(),
                )
            }
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
    )
}

/** Mode/phase-aware input placeholder (wireframe: "…입력하세요"; confirm: "수정할 내용…"). */
private fun placeholderFor(state: ChatContract.State): String = when {
    state.resultVisible -> "수정할 내용을 입력하세요…"
    state.mode == ChatMode.BrainDump -> "머릿속 생각을 그대로 쏟아내 보세요…"
    state.mode == ChatMode.QuickAdd -> "한 문장으로 할 일을 적어주세요…"
    state.mode == ChatMode.WhatNow -> "지금 상황을 편하게 말해주세요…"
    state.mode == ChatMode.Split -> "메시지를 입력하세요…"
    else -> "무엇이든 편하게 적어보세요…"
}
