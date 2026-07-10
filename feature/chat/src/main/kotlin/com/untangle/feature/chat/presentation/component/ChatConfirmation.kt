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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.designsystem.theme.defaultBadgeLabel
import com.untangle.feature.chat.presentation.ChatContract
import com.untangle.feature.chat.presentation.ChatMode
import com.untangle.feature.chat.presentation.minutesText
import com.untangle.feature.chat.presentation.whatNowRecommendation

/* --------------------------------------------------------------------------------------
 * Result cards for the Chat overlay (presentation/component) — the single card the design nests
 * under the AI turn for each mode: QuickAdd fields (Figma 127:7487), BrainDump rows (127:6124),
 * Split steps (196:22139), plus the Split target picker (196:20213) and the WhatNow pick (§7).
 * Dispatched from ChatMessageItem; the card is read-only once [ChatContract.State.committed] (the
 * flow continues in-conversation after 저장, so the card stays in scrollback without a second save).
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
 * QuickAdd single card (Figma 127:7487): 제목 / 예상 시간 / 메모(선택) fields — each a small label above
 * a value + a 연필 that opens the shared edit sheet — then [이대로 저장하기] / [다시 작성하기]. Title/
 * estimate/memo are all edited in [ChatCardDetailSheet]; the value rows reflect the committed draft.
 */
@Composable
private fun QuickAddResultCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val card = state.visibleCards.firstOrNull() ?: return
    val draft = state.effectiveDraft(card)
    val readOnly = state.committed
    val onEdit = { onIntent(ChatContract.Intent.OpenCardDetail(card.id)) }
    ResultCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            EditableField("제목", draft.title, isEmpty = draft.title.isBlank(), editable = !readOnly, onEdit = onEdit)
            FieldDivider()
            EditableField(
                label = "예상 시간",
                value = minutesText(draft.minutes) ?: "미정",
                isEmpty = draft.minutes == null,
                editable = !readOnly,
                onEdit = onEdit,
            )
            FieldDivider()
            EditableField(
                label = "메모(선택)",
                value = draft.memo.ifBlank { "비어있음" },
                isEmpty = draft.memo.isBlank(),
                editable = !readOnly,
                onEdit = onEdit,
            )
        }
        if (!readOnly) {
            CtaSection(
                saveText = "이대로 저장하기",
                retryText = "다시 작성하기",
                saveEnabled = true,
                onSave = { onIntent(ChatContract.Intent.Commit) },
                onRetry = { onIntent(ChatContract.Intent.Regenerate) },
            )
        }
    }
}

/** One labelled, editable field row (label caption / value body3 / trailing 연필). */
@Composable
private fun EditableField(
    label: String,
    value: String,
    isEmpty: Boolean,
    editable: Boolean,
    onEdit: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = label, style = UntangleTheme.typography.caption2, color = colors.label.alternative)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = value,
                style = UntangleTheme.typography.body3,
                color = if (isEmpty) colors.label.assistive else colors.label.normal,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (editable) {
                Icon(
                    imageVector = UntangleIcons.Pen,
                    contentDescription = "수정",
                    tint = colors.label.assistive,
                    modifier = Modifier
                        .size(20.dp)
                        .pressScaleClickable(onClick = onEdit),
                )
            }
        }
    }
}

/**
 * BrainDump result card (Figma 127:6124): a row per candidate (round check + title + 시간 + ⋯ 수정/삭제),
 * then [이대로 저장하기] / [다시 정리하기]. Only checked cards are saved (§0.4); [이대로 저장하기] is
 * disabled with nothing checked so it never dead-ends.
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
                        onDelete = { onIntent(ChatContract.Intent.DeleteCard(card.id)) },
                    )
                }
            }
        }
        if (!readOnly) {
            CtaSection(
                saveText = "이대로 저장하기",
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
    onDelete: () -> Unit,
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
        if (!readOnly) RowOverflowMenu(onEdit = onEdit, onDelete = onDelete)
    }
}

/**
 * Split step result card (Figma 196:22139): a row per step (드래그 핸들 + 제목 + ⋯ 수정/삭제), then
 * [이대로 저장하기] / [다시 쪼개기]. Steps have no checkbox — all steps are saved as ordered subtasks;
 * the handle is decorative (visual reorder affordance only). The ⋯ 수정하기 opens [ChatStepEditSheet].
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
                        onDelete = { onIntent(ChatContract.Intent.DeleteCard(card.id)) },
                    )
                }
            }
        }
        if (!readOnly) {
            CtaSection(
                saveText = "이대로 저장하기",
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
    onDelete: () -> Unit,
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
        if (!readOnly) RowOverflowMenu(onEdit = onEdit, onDelete = onDelete)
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
    importance: com.untangle.feature.chat.domain.model.Importance,
    minutes: Int?,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val level = importance.toPriorityLevel()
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
                    text = level.defaultBadgeLabel(),
                    leadingIcon = UntangleIcons.Flag,
                    backgroundColor = colors.priority(level).light,
                    contentColor = colors.priority(level).strong,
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

/** The in-card CTA: a primary [이대로/이 할 일 …] button over a quiet ↻ retry text button. */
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

/** ⋯ overflow (수정하기 / 삭제하기) on a result row (Figma 196:21754). */
@Composable
private fun RowOverflowMenu(onEdit: () -> Unit, onDelete: () -> Unit) {
    val colors = UntangleTheme.colors
    var expanded by remember { mutableStateOf(false) }
    Box {
        Icon(
            imageVector = UntangleIcons.MeatballHorizontal,
            contentDescription = "옵션",
            tint = colors.label.alternative,
            modifier = Modifier
                .size(20.dp)
                .pressScaleClickable(onClick = { expanded = true }),
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("수정하기", style = UntangleTheme.typography.body3, color = colors.label.strong) },
                leadingIcon = {
                    Icon(UntangleIcons.Pen, null, tint = colors.label.neutral, modifier = Modifier.size(18.dp))
                },
                onClick = {
                    expanded = false
                    onEdit()
                },
            )
            DropdownMenuItem(
                text = { Text("삭제하기", style = UntangleTheme.typography.body3, color = colors.label.strong) },
                leadingIcon = {
                    Icon(UntangleIcons.Trash, null, tint = colors.label.neutral, modifier = Modifier.size(18.dp))
                },
                onClick = {
                    expanded = false
                    onDelete()
                },
            )
        }
    }
}

/* ===== WhatNow (§7) — one pick + reason + 수락 / 다른 제안 ===== */

@Composable
internal fun WhatNowPickCard(
    state: ChatContract.State,
    onIntent: (ChatContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val pick = whatNowRecommendation(state.cvRejectedFirst)

    AiAttachmentRow {
        UntangleCard(
            modifier = Modifier.fillMaxWidth(),
            shape = UntangleTheme.shapes.sm,
            contentPadding = PaddingValues(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                UntangleBadge(text = "지금 이거 하나")
                Text(
                    text = pick.taskTitle,
                    style = UntangleTheme.typography.title3,
                    color = colors.label.strong,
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
                        leadingIcon = UntangleIcons.Check,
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
