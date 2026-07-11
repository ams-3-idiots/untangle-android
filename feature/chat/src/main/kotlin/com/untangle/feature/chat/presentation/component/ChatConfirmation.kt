package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.common.model.Importance
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxShape
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.priority
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatMode
import com.untangle.feature.chat.presentation.minutesText
import com.untangle.feature.chat.presentation.whatNowRecommendation

/* --------------------------------------------------------------------------------------
 * Result cards for the Chat overlay (presentation/component) — the single card the design nests
 * under the AI turn for each mode: QuickAdd card (Figma 127:7487), BrainDump rows (127:6124),
 * Split steps (196:22139), plus the Split target picker (196:20213) and the WhatNow pick (§7).
 * Dispatched from ChatMessageItem; the card is read-only once [ChatContract.State.committed] (the
 * flow continues in-conversation after 저장, so the card stays in scrollback without a second save).
 * Result rows edit via a corner 연필 only — the design has no per-row 삭제 (#117 §2).
 * ------------------------------------------------------------------------------------ */

/* ===== Result confirmation card (BD / QuickAdd / Split steps) ===== */

@Composable
internal fun ConfirmationList(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    AiAttachmentRow {
        when (state.mode) {
            ChatMode.QuickAdd -> QuickAddResultCard(state, onIntent)
            ChatMode.BrainDump -> BrainDumpResultCard(state, onIntent)
            ChatMode.Split -> SplitStepsResultCard(state, onIntent)
            else -> Unit
        }
    }
}

/** The white result-card surface (Figma Chat/Basic result card — radius 10 (`shapes.sm`), pad 16). */
@Composable
private fun ResultCard(content: @Composable ColumnScope.() -> Unit) {
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.sm,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            content = content,
        )
    }
}

/**
 * QuickAdd compact single card (Figma 127:7487, #5a): the task title with a corner 연필, then a meta
 * row [⚑ 중요도 배지 · • · 🕐 예상 시간], then [저장하기] / [다시 작성하기]. The 연필 opens the shared edit
 * sheet ([ChatCardDetailSheet]) where title/memo/importance/estimate are edited; the card reflects
 * the committed draft (memo is not shown on the card — it is saved via the draft on 담기).
 */
@Composable
private fun QuickAddResultCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val card = state.visibleCards.firstOrNull() ?: return
    val draft = state.effectiveDraft(card)
    val readOnly = state.committed
    ResultCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = draft.title.ifBlank { "새 할 일" },
                    style = UntangleTheme.typography.subtitle1,
                    color = colors.label.strong,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!readOnly) {
                    Icon(
                        imageVector = UntangleIcons.Pen,
                        contentDescription = "수정",
                        tint = colors.label.assistive,
                        modifier = Modifier
                            .size(20.dp)
                            .pressScaleClickable(onClick = { onIntent(ChatContract.Intent.OpenCardDetail(card.id)) }),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UntangleBadge(
                    text = draft.importance.label,
                    leadingIcon = UntangleIcons.Flag,
                    backgroundColor = colors.priority(draft.importance).light,
                    contentColor = colors.priority(draft.importance).strong,
                )
                minutesText(draft.minutes)?.let { time ->
                    Text(text = "•", style = UntangleTheme.typography.caption1, color = colors.label.assistive)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = UntangleIcons.Time,
                            contentDescription = null,
                            tint = colors.label.neutral,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(text = time, style = UntangleTheme.typography.caption1, color = colors.label.neutral)
                    }
                }
            }
        }
        if (!readOnly) {
            CtaSection(
                saveText = "저장하기",
                retryText = "다시 작성하기",
                saveEnabled = true,
                onSave = { onIntent(ChatContract.Intent.Commit) },
                onRetry = { onIntent(ChatContract.Intent.Regenerate) },
            )
        }
    }
}

/**
 * BrainDump result card (Figma 127:6124): a row per candidate (네모 체크 + 제목 + 시간 + 연필 수정), then
 * [저장하기] / [다시 정리하기]. Only checked cards are saved (§0.4); [저장하기] is disabled with nothing
 * checked so it never dead-ends. Rows edit only (no 삭제 — #117 §2); unchecking excludes a row.
 */
@Composable
private fun BrainDumpResultCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val readOnly = state.committed
    ResultCard {
        Column {
            state.visibleCards.forEachIndexed { index, card ->
                key(card.id) {
                    if (index > 0) FieldDivider()
                    val draft = state.effectiveDraft(card)
                    BrainDumpRow(
                        title = draft.title,
                        minutes = draft.minutes,
                        checked = state.isChecked(card.id),
                        readOnly = readOnly,
                        onToggle = { onIntent(ChatContract.Intent.ToggleCard(card.id)) },
                        onEdit = { onIntent(ChatContract.Intent.OpenCardDetail(card.id)) },
                    )
                }
            }
        }
        if (!readOnly) {
            CtaSection(
                saveText = "저장하기",
                retryText = "다시 정리하기",
                saveEnabled = state.commitCount > 0,
                onSave = { onIntent(ChatContract.Intent.Commit) },
                onRetry = { onIntent(ChatContract.Intent.Regenerate) },
            )
        }
    }
}

@Composable
private fun BrainDumpRow(
    title: String,
    minutes: Int?,
    checked: Boolean,
    readOnly: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        UntangleCheckbox(
            checked = checked,
            onToggle = { if (!readOnly) onToggle() },
            size = 24.dp,
            shape = UntangleCheckboxShape.Box,
        )
        Text(
            text = title,
            style = UntangleTheme.typography.body1,
            color = colors.label.strong,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        minutesText(minutes)?.let {
            Text(text = it, style = UntangleTheme.typography.body3, color = colors.label.neutral)
        }
        if (!readOnly) RowEditButton(onEdit)
    }
}

/**
 * Split step result card (Figma 196:22139): a row per step (드래그 핸들 + 제목 + 연필 수정), then
 * [저장하기] / [다시 쪼개기]. Steps have no checkbox — all steps are saved as ordered subtasks; the
 * handle is decorative (visual reorder affordance only). The 연필 opens [ChatStepEditSheet].
 */
@Composable
private fun SplitStepsResultCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val readOnly = state.committed
    ResultCard {
        Column {
            state.visibleCards.forEachIndexed { index, card ->
                key(card.id) {
                    if (index > 0) FieldDivider()
                    val draft = state.effectiveDraft(card)
                    SplitStepRow(
                        title = draft.title,
                        readOnly = readOnly,
                        onEdit = { onIntent(ChatContract.Intent.OpenCardDetail(card.id)) },
                    )
                }
            }
        }
        if (!readOnly) {
            CtaSection(
                saveText = "저장하기",
                retryText = "다시 쪼개기",
                saveEnabled = state.visibleCards.isNotEmpty(),
                onSave = { onIntent(ChatContract.Intent.Commit) },
                onRetry = { onIntent(ChatContract.Intent.Regenerate) },
            )
        }
    }
}

@Composable
private fun SplitStepRow(
    title: String,
    readOnly: Boolean,
    onEdit: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        // Drag handle — visual reorder affordance only (no actual drag in the mock).
        Icon(
            imageVector = UntangleIcons.Handle,
            contentDescription = null,
            tint = colors.label.assistive,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = title,
            style = UntangleTheme.typography.body1,
            color = colors.label.strong,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!readOnly) RowEditButton(onEdit)
    }
}

/* ===== Split target picker card (§5 (a), Figma 196:20213) ===== */

/**
 * The Split target picker card: the real active todos (check + title + ⚑중요도 배지 + 🕐예상 시간),
 * single-select, then [이 할 일 쪼개기]. When there are none, guides the user to add a todo first.
 */
@Composable
internal fun SplitTargetPicker(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    AiAttachmentRow {
        UntangleCard(
            modifier = Modifier.fillMaxWidth(),
            shape = UntangleTheme.shapes.sm,
            contentPadding = PaddingValues(16.dp),
        ) {
            if (state.splitCandidates.isEmpty()) {
                Text(
                    text = "쪼갤 할 일이 없어요. 먼저 할 일을 추가하면 여기서 잘게 쪼갤 수 있어요.",
                    style = UntangleTheme.typography.body3,
                    color = UntangleTheme.colors.label.neutral,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column {
                        state.splitCandidates.forEachIndexed { index, candidate ->
                            key(candidate.id) {
                                if (index > 0) FieldDivider()
                                SplitCandidateRow(
                                    title = candidate.title,
                                    importance = candidate.importance,
                                    minutes = candidate.estimatedMinutes,
                                    selected = state.splitPickSelectionId == candidate.id,
                                    onSelect = { onIntent(ChatContract.Intent.SelectSplitCandidate(candidate)) },
                                )
                            }
                        }
                    }
                    CardSaveButton(
                        text = "이 할 일 쪼개기",
                        onClick = { onIntent(ChatContract.Intent.ConfirmSplitTarget) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.splitPickSelectionId != null,
                    )
                }
            }
        }
    }
}

@Composable
private fun SplitCandidateRow(
    title: String,
    importance: Importance,
    minutes: Int?,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        UntangleCheckbox(checked = selected, onToggle = onSelect, size = 24.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = UntangleTheme.typography.body1,
                color = colors.label.strong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                UntangleBadge(
                    text = importance.label,
                    leadingIcon = UntangleIcons.Flag,
                    backgroundColor = colors.priority(importance).light,
                    contentColor = colors.priority(importance).strong,
                )
                minutesText(minutes)?.let {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = UntangleIcons.Time,
                            contentDescription = null,
                            tint = colors.label.neutral,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(text = it, style = UntangleTheme.typography.caption1, color = colors.label.neutral)
                    }
                }
            }
        }
    }
}

/* ===== Shared card controls ===== */

/** Full-width hairline between fields/rows inside a result card (`line.light`). */
@Composable
private fun FieldDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(UntangleTheme.dimens.hairline)
            .background(UntangleTheme.colors.line.light),
    )
}

/** The corner 연필 that opens a row/card's edit sheet (§0.4 수정 — result rows edit only, #117 §2). */
@Composable
private fun RowEditButton(onEdit: () -> Unit) {
    Icon(
        imageVector = UntangleIcons.Pen,
        contentDescription = "수정",
        tint = UntangleTheme.colors.label.alternative,
        modifier = Modifier
            .size(20.dp)
            .pressScaleClickable(onClick = onEdit),
    )
}

/** The in-card CTA: a primary [저장하기 / 이 할 일 …] button over a quiet ↻ retry text button. */
@Composable
private fun CtaSection(
    saveText: String,
    retryText: String,
    saveEnabled: Boolean,
    onSave: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CardSaveButton(text = saveText, onClick = onSave, modifier = Modifier.fillMaxWidth(), enabled = saveEnabled)
        CardRetryButton(text = retryText, onClick = onRetry)
    }
}

/** In-card primary save button (Figma: violet rounded-10 rectangle, not the pill atom). */
@Composable
private fun CardSaveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = UntangleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(UntangleTheme.shapes.sm)
            .background(if (enabled) colors.primary.normal else colors.label.disable)
            .pressScaleClickable(onClick = onClick, enabled = enabled)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(text = text, style = UntangleTheme.typography.subtitle2, color = colors.staticWhite)
    }
}

/** In-card quiet retry (↻ + grey caption): 다시 작성하기 / 다시 정리하기 / 다시 쪼개기. */
@Composable
private fun CardRetryButton(text: String, onClick: () -> Unit) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.pressScaleClickable(onClick = onClick),
    ) {
        Icon(
            imageVector = UntangleIcons.Refresh,
            contentDescription = null,
            tint = colors.label.alternative,
            modifier = Modifier.size(16.dp),
        )
        Text(text = text, style = UntangleTheme.typography.caption2, color = colors.label.alternative)
    }
}

/* ===== WhatNow (§7 · §8c) — one pick + reason + 저장 / 다시 작성하기 ===== */

/**
 * WhatNow pick card (§8c): the single recommendation + 이유 + 첫 단계, then the standard [저장하기] /
 * [다시 작성하기] CTA (no "지금 이거 하나" badge, no 수락/다른 제안 — #117 §8). 저장 commits the pick as a
 * top-level todo like the other modes; the CTA hides once committed (the flow continues below).
 */
@Composable
internal fun WhatNowPickCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val pick = whatNowRecommendation()

    AiAttachmentRow {
        UntangleCard(
            modifier = Modifier.fillMaxWidth(),
            shape = UntangleTheme.shapes.sm,
            contentPadding = PaddingValues(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = pick.taskTitle,
                    style = UntangleTheme.typography.title3,
                    color = colors.label.strong,
                )
                SoftTile(label = "이유", value = pick.reason, emphasised = false)
                pick.firstStep?.let { SoftTile(label = "첫 단계", value = it, emphasised = true) }

                if (!state.committed) {
                    CtaSection(
                        saveText = "저장하기",
                        retryText = "다시 작성하기",
                        saveEnabled = true,
                        onSave = { onIntent(ChatContract.Intent.Commit) },
                        onRetry = { onIntent(ChatContract.Intent.Regenerate) },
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
            .background(if (emphasised) colors.primary.lighter else colors.background.gray)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = UntangleTheme.typography.caption2,
            color = if (emphasised) colors.primary.dark else colors.label.neutral,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = value,
            style = UntangleTheme.typography.body3,
            color = if (emphasised) colors.primary.dark else colors.label.strong,
            fontWeight = if (emphasised) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
