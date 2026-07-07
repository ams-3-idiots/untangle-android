package com.untangle.feature.chat.presentation

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleCheckRow
import com.untangle.core.ui.component.UntangleInputBar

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
 * neutral mode chips, and the Split target / clarify-answer rows (core:ui
 * [UntangleCheckRow] inside a tappable card).
 *
 * Screen-only composables (bubbles, panels, cards, typing indicator, CTA bar) are
 * `private` below — chat-specific and not shared. Shared atoms come from core:designsystem;
 * the input bar is core:ui's [UntangleInputBar]; the transcript model/reducer lives in
 * `ChatMessage.kt`.
 */
@Composable
internal fun ChatScreen(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current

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
            .background(UntangleTheme.colors.paper)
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
            CommitBar(count = state.commitCount, onCommit = { onIntent(ChatContract.Intent.Commit) })
        }

        ChatInputStrip(state = state, onIntent = onIntent)
    }
}

/* --------------------------------------------------------------------------------------
 * Header
 * ------------------------------------------------------------------------------------ */

/** "AI Co-Planner" title + reset control (when a mode is active) + Split context card. */
@Composable
private fun ChatHeader(
    state: ChatContract.State,
    onReset: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            .padding(top = 16.dp, bottom = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "AI Co-Planner",
                style = UntangleTheme.typography.title1,
                color = UntangleTheme.colors.ink,
                modifier = Modifier.weight(1f),
            )
            if (state.mode != ChatMode.None) {
                IconPill(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "처음으로",
                    onClick = onReset,
                )
            }
        }

        if (state.mode == ChatMode.Split && state.splitTarget != null) {
            Spacer(Modifier.height(12.dp))
            ContextCard(title = state.splitTarget)
        }
    }
}

/** 38dp round paper-sunk pill holding a single icon (header control). */
@Composable
private fun IconPill(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .pressScaleClickable(onClick = onClick)
            .size(38.dp)
            .clip(UntangleTheme.shapes.pill)
            .background(UntangleTheme.colors.paperSunk),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = UntangleTheme.colors.ink,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** "대화 중인 항목" context card mounted for a context-entered Split (§5 (b)). */
@Composable
private fun ContextCard(title: String) {
    val colors = UntangleTheme.colors
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.lg,
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(UntangleTheme.dimens.iconTile)
                    .clip(UntangleTheme.shapes.sm)
                    .background(colors.primaryTint),
            ) {
                Icon(
                    imageVector = Icons.Filled.TrackChanges,
                    contentDescription = null,
                    tint = colors.primaryDeep,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column {
                Text(
                    text = "쪼갤 항목",
                    style = UntangleTheme.typography.caption2,
                    color = colors.inkSoft,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = title,
                    style = UntangleTheme.typography.body3,
                    color = colors.ink,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/* --------------------------------------------------------------------------------------
 * Transcript dispatch
 * ------------------------------------------------------------------------------------ */

@Composable
private fun ChatMessageItem(
    message: ChatMessage,
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    when (message) {
        is ChatMessage.Ai -> AiMessage(message.text)
        is ChatMessage.User -> UserMessage(message.text)
        ChatMessage.Typing -> TypingIndicator()
        ChatMessage.ProcessingBadge -> ProcessingBadgeRow()
        ChatMessage.Confirmation -> ConfirmationList(state = state, onIntent = onIntent)
        ChatMessage.WhatNowPick -> WhatNowPickCard(state = state, onIntent = onIntent)
    }
}

/* --------------------------------------------------------------------------------------
 * Bubbles
 * ------------------------------------------------------------------------------------ */

/** AI co-planner bubble: left-aligned grey (`paperSunk`) bubble (design wireframe chat1/2). */
@Composable
private fun AiMessage(text: String) {
    val colors = UntangleTheme.colors
    Row(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(UntangleTheme.shapes.lg)
                .background(colors.paperSunk)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(text = text, style = UntangleTheme.typography.body2, color = colors.ink)
        }
    }
}

/** User bubble: right-aligned lavender (`primaryTint`) bubble with dark ink (wireframe). */
@Composable
private fun UserMessage(text: String) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(UntangleTheme.shapes.lg)
                .background(colors.primaryTint)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(text = text, style = UntangleTheme.typography.body2, color = colors.ink)
        }
    }
}

/* --------------------------------------------------------------------------------------
 * Typing indicator (design wireframe chat2)
 * ------------------------------------------------------------------------------------ */

@Composable
private fun TypingIndicator() {
    val colors = UntangleTheme.colors
    Row(modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(UntangleTheme.shapes.lg)
                .background(colors.paperSunk)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            repeat(3) { index -> TypingDot(delayMillis = index * 160) }
        }
    }
}

/** One pulsing dot of the typing indicator (staggered by [delayMillis]). */
@Composable
private fun TypingDot(delayMillis: Int) {
    val transition = rememberInfiniteTransition(label = "typing-dot")
    val dotAlpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 500, delayMillis = delayMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dot-alpha",
    )
    Box(
        modifier = Modifier
            .size(UntangleTheme.dimens.space2)
            .clip(UntangleTheme.shapes.pill)
            .background(UntangleTheme.colors.inkSoft)
            .alpha(dotAlpha),
    )
}

/* --------------------------------------------------------------------------------------
 * "처리 완료" status badge (design wireframe chat3)
 * ------------------------------------------------------------------------------------ */

@Composable
private fun ProcessingBadgeRow() {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = null,
            tint = colors.primaryLight,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = "처리 완료",
            style = UntangleTheme.typography.subtitle2,
            color = colors.primaryLight,
        )
    }
}

/* --------------------------------------------------------------------------------------
 * Pinned bottom panel (above the input bar) — idle greeting + mode chips, Split option rows
 * ------------------------------------------------------------------------------------ */

/**
 * State-derived panel pinned between the transcript and the input bar. Design: option
 * pickers stack above the input bar instead of living inside the conversation. Three
 * phases render a panel; every other phase renders nothing:
 * - [ChatMode.None] → greeting title + the four mode chips (§0.2 진입 시 인사 + 칩 4개).
 * - Split before a target → [SPLIT_TARGETS] check rows (§5 (a)).
 * - Split before the clarify answer → [SPLIT_ANSWERS] check rows + [건너뛰기] (§5 skippable).
 */
@Composable
private fun ChatBottomPanel(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    when {
        state.mode == ChatMode.None -> IdleGreetingPanel(onIntent)
        state.mode == ChatMode.Split && state.splitTarget == null -> SplitTargetPanel(onIntent)
        state.mode == ChatMode.Split && state.splitTarget != null && !state.questionResolved ->
            SplitAnswerPanel(onIntent)
        else -> Unit
    }
}

/** Idle greeting: bottom-anchored, left-aligned title + four neutral mode chips (design). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdleGreetingPanel(onIntent: (ChatContract.Intent) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "일정을 관리해볼까요?",
            style = UntangleTheme.typography.title1,
            color = UntangleTheme.colors.ink,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UntangleChip(
                text = "할일 추가",
                onClick = { onIntent(ChatContract.Intent.SelectMode(ChatMode.QuickAdd)) },
                style = UntangleChipStyle.Neutral,
                leadingIcon = Icons.Filled.Edit,
            )
            UntangleChip(
                text = "할일 쏟아내기",
                onClick = { onIntent(ChatContract.Intent.SelectMode(ChatMode.BrainDump)) },
                style = UntangleChipStyle.Neutral,
                leadingIcon = Icons.Filled.Celebration,
            )
            UntangleChip(
                text = "지금 한개 정하기",
                onClick = { onIntent(ChatContract.Intent.SelectMode(ChatMode.WhatNow)) },
                style = UntangleChipStyle.Neutral,
                leadingIcon = Icons.Filled.TrackChanges,
            )
            UntangleChip(
                text = "쪼개기",
                onClick = { onIntent(ChatContract.Intent.SelectMode(ChatMode.Split)) },
                style = UntangleChipStyle.Neutral,
                leadingIcon = Icons.Filled.ContentCut,
            )
        }
    }
}

/** Split target rows (§5 (a) — mock 활성 목록 3건), one tap/check selects the target. */
@Composable
private fun SplitTargetPanel(onIntent: (ChatContract.Intent) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.gutter)
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SPLIT_TARGETS.forEach { target ->
            OptionCheckRow(
                text = target,
                onSelect = { onIntent(ChatContract.Intent.PickSplitTarget(target)) },
            )
        }
    }
}

/** Split clarify-answer rows + [건너뛰기] (§5 skippable). */
@Composable
private fun SplitAnswerPanel(onIntent: (ChatContract.Intent) -> Unit) {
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
private fun OptionCheckRow(text: String, onSelect: () -> Unit) {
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
 * Common confirmation UI (§0.4 확정 UI)
 * ------------------------------------------------------------------------------------ */

/** The suggestion cards still in play, each with check/수정/제외. */
@Composable
private fun ConfirmationList(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        state.visibleCards.forEach { card ->
            key(card.id) {
                ConfirmationCard(
                    card = card,
                    checked = state.isChecked(card.id),
                    onToggle = { onIntent(ChatContract.Intent.ToggleCard(card.id)) },
                    onExclude = { onIntent(ChatContract.Intent.ExcludeCard(card.id)) },
                )
            }
        }
    }
}

/**
 * One AI suggestion card: round check toggle + title + "N단계 · 예상 M분" meta, with 수정
 * (inline cosmetic rename — mock, §0.4 수정은 mock 수준) and 제외 (removes the card → 보관함
 * concept, distinct from unchecking — §0.4-2) actions. Title/estimate only (§0.5, no date).
 */
@Composable
private fun ConfirmationCard(
    card: SuggestionCard,
    checked: Boolean,
    onToggle: () -> Unit,
    onExclude: () -> Unit,
) {
    val colors = UntangleTheme.colors
    // Inline-edit draft is ephemeral UI-local state (cosmetic mock — 담기 just dismisses).
    var editing by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf(card.title) }

    val meta = listOfNotNull(
        card.order?.let { "${it}단계" },
        estimateLabel(card.estimateMinutes),
    ).joinToString(" · ")

    UntangleCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
            ) {
                UntangleCheckbox(checked = checked, onToggle = onToggle)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (editing) {
                        UntangleTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = "제목 수정",
                        )
                    } else {
                        Text(
                            text = draft,
                            style = UntangleTheme.typography.subtitle1,
                            color = colors.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (meta.isNotEmpty()) {
                        Text(text = meta, style = UntangleTheme.typography.caption1, color = colors.inkSoft)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UntangleButton(
                    text = if (editing) "완료" else "수정",
                    onClick = { editing = !editing },
                    style = UntangleButtonStyle.Text,
                    role = UntangleButtonRole.Assistive,
                    size = UntangleButtonSize.Small,
                    leadingIcon = Icons.Filled.Edit,
                )
                UntangleButton(
                    text = "제외",
                    onClick = onExclude,
                    style = UntangleButtonStyle.Text,
                    role = UntangleButtonRole.Assistive,
                    size = UntangleButtonSize.Small,
                    leadingIcon = Icons.Filled.Close,
                )
            }
        }
    }
}

/**
 * The pinned 담기 CTA footer (§0.4 확정 원칙). Full-width primary button with the checked
 * count + a caption clarifying the 담기 / 보관함 semantics (replaces the wireframe's
 * "자동 추가" caption, which contradicts the 확정 원칙).
 */
@Composable
private fun CommitBar(count: Int, onCommit: () -> Unit) {
    val colors = UntangleTheme.colors
    val hairline = UntangleTheme.dimens.hairline
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.white)
            .drawBehind {
                drawLine(
                    color = colors.border,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = hairline.toPx(),
                )
            }
            .padding(horizontal = UntangleTheme.dimens.gutter, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        UntangleButton(
            text = "담기 ($count)",
            onClick = onCommit,
            modifier = Modifier.fillMaxWidth(),
            style = UntangleButtonStyle.Solid,
            role = UntangleButtonRole.Primary,
            size = UntangleButtonSize.Large,
            leadingIcon = Icons.Filled.Check,
            enabled = count > 0,
        )
        Text(
            text = "체크한 항목이 리스트에 담겨요 · 제외한 항목은 보관함에 보관돼요 (유실 없음)",
            style = UntangleTheme.typography.caption2,
            color = colors.inkSoft,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/* --------------------------------------------------------------------------------------
 * WhatNow (§7) — one pick + reason + 수락 / 다른 제안
 * ------------------------------------------------------------------------------------ */

@Composable
private fun WhatNowPickCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val pick = whatNowRecommendation(state.cvRejectedFirst)

    UntangleCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            UntangleBadge(text = "지금 이거 하나")
            Text(
                text = pick.taskTitle,
                style = UntangleTheme.typography.title3,
                color = colors.ink,
            )
            SoftTile(label = "이유", value = pick.reason, emphasised = false)
            pick.firstStep?.let { SoftTile(label = "첫 단계", value = it, emphasised = true) }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UntangleButton(
                    text = "수락",
                    onClick = { onIntent(ChatContract.Intent.AcceptPick) },
                    style = UntangleButtonStyle.Solid,
                    role = UntangleButtonRole.Primary,
                    size = UntangleButtonSize.Large,
                    leadingIcon = Icons.Filled.Check,
                )
                if (!state.cvRejectedFirst) {
                    UntangleButton(
                        text = "다른 제안",
                        onClick = { onIntent(ChatContract.Intent.RequestAnotherPick) },
                        style = UntangleButtonStyle.Solid,
                        role = UntangleButtonRole.Assistive,
                        size = UntangleButtonSize.Large,
                    )
                }
            }
        }
    }
}

/** A soft rounded tile with a muted label + value (WhatNow reason / first step). */
@Composable
private fun SoftTile(label: String, value: String, emphasised: Boolean) {
    val colors = UntangleTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.md)
            .background(if (emphasised) colors.primaryTint else colors.paper)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = UntangleTheme.typography.caption2,
            color = if (emphasised) colors.primaryDeep else colors.inkSoft,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = value,
            style = UntangleTheme.typography.body3,
            color = if (emphasised) colors.primaryDeep else colors.ink,
            fontWeight = if (emphasised) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

/* --------------------------------------------------------------------------------------
 * Input bar (core:ui UntangleInputBar wrapped in a white strip with a top hairline)
 * ------------------------------------------------------------------------------------ */

@Composable
private fun ChatInputStrip(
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
            .background(colors.white)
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
