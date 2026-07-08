package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleInputBar
import com.untangle.feature.todo.domain.model.Importance
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.presentation.TodoContract

/**
 * Manual-add sheet (spec §4 + §4-C ③): title + the shared **controlled** [UntangleInputBar]
 * (core:ui, TEA-326) + a chip row [우선순위][걸리는 시간][⋯]. The title draft is hoisted **here**
 * (the input bar is consumed controlled — `value`/`onValueChange`) so the [⋯] chip can read it:
 * with a non-blank draft it inserts immediately (with the picked importance/estimate) and hands off
 * to that new todo's edit sheet ([onMore] → [TodoContract.Intent.AddThenEdit]); a blank draft is
 * ignored. The 우선순위/걸리는 시간 chips open the shared [사진4] dropdown; their picks are
 * sheet-local (`Importance?`/`Int?`, null = untouched → MEDIUM/none on submit). Send / IME inserts
 * immediately (§2, zero latency, [onSubmit]) and closes the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddTodoSheet(
    onSubmit: (title: String, importance: Importance, minutes: Int?) -> Unit,
    onMore: (title: String, importance: Importance, minutes: Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    var titleDraft by rememberSaveable { mutableStateOf("") }
    var importanceDraft by rememberSaveable { mutableStateOf<Importance?>(null) }
    var minutesDraft by rememberSaveable { mutableStateOf<Int?>(null) }

    UntangleBottomSheet(onDismissRequest = onDismiss) {
        Text(
            text = "다음은 뭘 해야 할까요?",
            style = UntangleTheme.typography.title2,
            color = colors.ink,
        )
        Spacer(Modifier.height(dimens.space4))

        // Controlled consumption (TEA-326 확장, coordinator-approved): the sheet owns the draft so
        // [⋯] can read it; the caller clears on send (controlled mode does not auto-clear).
        UntangleInputBar(
            value = titleDraft,
            onValueChange = { titleDraft = it },
            onSend = { title ->
                onSubmit(title, importanceDraft ?: Importance.MEDIUM, minutesDraft)
                titleDraft = ""
            },
            placeholder = "할 일을 빠르게 적어보세요",
        )
        Spacer(Modifier.height(dimens.space3))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(dimens.space2),
            verticalArrangement = Arrangement.spacedBy(dimens.space2),
        ) {
            ImportancePickerChip(
                importance = importanceDraft,
                reflectValue = true,
                onSelect = { importanceDraft = it },
            )
            EstimatePickerChip(
                minutes = minutesDraft,
                reflectValue = true,
                onSelect = { minutesDraft = it },
            )
            // [⋯] — insert the current draft immediately + hand off to its edit sheet (§4-C ③).
            // Blank draft is ignored (mirrors the input bar's blank-submit filter).
            UntangleChip(
                text = "⋯",
                onClick = {
                    val title = titleDraft.trim()
                    if (title.isNotEmpty()) {
                        onMore(title, importanceDraft ?: Importance.MEDIUM, minutesDraft)
                        titleDraft = ""
                    }
                },
                style = UntangleChipStyle.Neutral,
            )
        }
    }
}

/**
 * Long-press options sheet (spec §3 + §4-B ③): the todo title, then the three actions —
 * 수정 / 보관 / 삭제. 수정 hands off to the edit sheet ([EditTodoSheet]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TodoOptionsSheet(
    target: Todo,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    UntangleBottomSheet(onDismissRequest = { onIntent(TodoContract.Intent.CloseOptions) }) {
        Text(
            text = target.title,
            style = UntangleTheme.typography.title3,
            color = colors.ink,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space3))

        SheetOption(
            icon = Icons.Outlined.Edit,
            label = "수정",
            iconTint = colors.ink,
            textColor = colors.ink,
            onClick = { onIntent(TodoContract.Intent.EditTarget) },
        )
        SheetOption(
            icon = Icons.Filled.Archive,
            label = "나중으로",
            iconTint = colors.ink,
            textColor = colors.ink,
            onClick = { onIntent(TodoContract.Intent.ArchiveTarget) },
        )
        SheetOption(
            icon = Icons.Outlined.DeleteOutline,
            label = "삭제",
            iconTint = colors.danger,
            textColor = colors.danger,
            onClick = { onIntent(TodoContract.Intent.DeleteTarget) },
        )
    }
}

/**
 * Edit sheet (§4-B ③ + §4-C ② re-composition, [사진3]): handle + header actions (X close 40 /
 * ⋯ 40 with a {보관, 삭제} dropdown), an importance-tinted 28dp check + inline title editor
 * (title1 — the 24sp slot), an **always-visible inline 메모 field** (§4-C ② — the old [메모] chip
 * is removed), the chip row [⚑ 우선순위][⏰ 걸리는 시간] whose taps open the shared [사진4] dropdown
 * (immediate apply), the full-width lavender [할 일 쪼개기] button (opens the Chat 쪼개기 overlay with
 * this todo as context — §5 (b), #84), and the 하위 작업 section (same [SubtaskRow] as the card's inline expand + an add field
 * inserting immediately with `parentId`). The mockup's 미리 알림·태그 stay excluded — no such
 * fields in the §0.3 schema.
 *
 * Save model: **즉시 반영** (§2 zero-latency grammar) — every field change (title / memo / the two
 * dropdown picks) dispatches [TodoContract.Intent.UpdateDetails] with the sheet's full current
 * draft; X just closes. Drafts are sheet-local (`rememberSaveable` keyed by [target] id) so Room
 * re-emissions refresh the subtask list/check states without ever clobbering in-progress typing.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EditTodoSheet(
    target: Todo,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography

    var titleDraft by rememberSaveable(target.id) { mutableStateOf(target.title) }
    var memoDraft by rememberSaveable(target.id) { mutableStateOf(target.memo.orEmpty()) }
    var importanceDraft by rememberSaveable(target.id) { mutableStateOf(target.importance) }
    var minutesDraft by rememberSaveable(target.id) { mutableStateOf(target.estimatedMinutes) }

    /**
     * 즉시 반영: push the whole current draft — partial UPDATE, status/raw/parentId preserved.
     * A blank title falls back to the last persisted [target.title] so clearing the field
     * mid-edit still lets the sibling fields (memo/importance/estimate) persist instead of the
     * whole update being vetoed and lost on close.
     */
    fun pushUpdate() = onIntent(
        TodoContract.Intent.UpdateDetails(
            id = target.id,
            title = titleDraft.ifBlank { target.title },
            memo = memoDraft,
            importance = importanceDraft,
            estimatedMinutes = minutesDraft,
        ),
    )

    UntangleBottomSheet(onDismissRequest = { onIntent(TodoContract.Intent.CloseEdit) }) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .imePadding(),
        ) {
            // Header: X (close, edits are already saved) — ⋯ ({보관, 삭제} re-surfaced).
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UntangleIconButton(
                    icon = Icons.Filled.Close,
                    onClick = { onIntent(TodoContract.Intent.CloseEdit) },
                    contentDescription = "닫기",
                    style = UntangleIconButtonStyle.Neutral,
                )
                Box {
                    var menuOpen by remember { mutableStateOf(false) }
                    UntangleIconButton(
                        icon = Icons.Filled.MoreHoriz,
                        onClick = { menuOpen = true },
                        contentDescription = "더 보기",
                        style = UntangleIconButtonStyle.Neutral,
                    )
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        modifier = Modifier.background(colors.white),
                    ) {
                        DropdownMenuItem(
                            text = { Text("나중으로", style = typography.body1, color = colors.ink) },
                            onClick = {
                                menuOpen = false
                                onIntent(TodoContract.Intent.ArchiveFromEdit)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("삭제", style = typography.body1, color = colors.danger) },
                            onClick = {
                                menuOpen = false
                                onIntent(TodoContract.Intent.DeleteFromEdit)
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(dimens.space4))

            // Check 28 (§4-C ① — importance-tinted, reflecting the live draft) + inline title
            // editor (24sp — title1, the 시트/상세 타이틀 slot).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.space3),
            ) {
                UntangleCheckbox(
                    checked = target.status == TaskStatus.DONE,
                    onToggle = { onIntent(TodoContract.Intent.ToggleDone(target)) },
                    color = colors.priority(importanceDraft.toPriorityLevel()).leftBorder,
                )
                BasicTextField(
                    value = titleDraft,
                    onValueChange = {
                        titleDraft = it
                        pushUpdate()
                    },
                    textStyle = typography.title1.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (titleDraft.isEmpty()) {
                            Text(text = "할 일 제목", color = colors.inkSoft, style = typography.title1)
                        }
                        inner()
                    },
                )
            }
            Spacer(Modifier.height(dimens.space4))

            // §4-C ②: inline 메모 field, always visible (the old [메모] chip is removed).
            UntangleTextField(
                value = memoDraft,
                onValueChange = {
                    memoDraft = it
                    pushUpdate()
                },
                placeholder = "메모",
                shape = UntangleTheme.shapes.lg,
                singleLine = false,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(dimens.space3))

            // §4-C ②: chip row [⚑ 우선순위][⏰ 걸리는 시간] → shared [사진4] dropdown, immediate apply.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                verticalArrangement = Arrangement.spacedBy(dimens.space2),
            ) {
                ImportancePickerChip(
                    importance = importanceDraft,
                    reflectValue = false,
                    onSelect = {
                        importanceDraft = it
                        pushUpdate()
                    },
                )
                EstimatePickerChip(
                    minutes = minutesDraft,
                    reflectValue = false,
                    onSelect = {
                        minutesDraft = it
                        pushUpdate()
                    },
                )
            }
            Spacer(Modifier.height(dimens.space4))

            // [할 일 쪼개기] — full-width lavender (Solid/Secondary): closes this sheet and opens the
            // Chat 쪼개기 overlay with this todo as context (§5 (b), picker skipped, #84). The AI
            // breakdown is still a scripted mock, but committed steps persist as real subtasks.
            UntangleButton(
                text = "할 일 쪼개기",
                onClick = { onIntent(TodoContract.Intent.SplitTodo) },
                role = UntangleButtonRole.Secondary,
                leadingIcon = Icons.Filled.AutoAwesome,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(dimens.space5))

            // 하위 작업 — same row component as the card's inline expand (§4-B ②/③ 공유).
            Text(
                text = "하위 작업",
                style = typography.subtitle1,
                color = colors.ink,
            )
            if (target.subtasks.isNotEmpty()) {
                Spacer(Modifier.height(dimens.space2))
                Column(verticalArrangement = Arrangement.spacedBy(dimens.space1)) {
                    target.subtasks.forEach { subtask ->
                        SubtaskRow(
                            subtask = subtask,
                            onToggle = { onIntent(TodoContract.Intent.ToggleSubtask(subtask)) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(dimens.space3))
            AddSubtaskField(onSubmit = { title -> onIntent(TodoContract.Intent.AddSubtask(title)) })
        }
    }
}

/**
 * The [+ 하위 작업 추가] input (§4-B ③ — mockup's bordered rounded field, no send button):
 * a leading + glyph and a plain field; IME Done inserts immediately with `parentId` and clears.
 * Screen-private on purpose — the 1-consumer shape (bordered, sendless) is this sheet's own.
 */
@Composable
internal fun AddSubtaskField(
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    var draft by rememberSaveable { mutableStateOf("") }
    val submit: () -> Unit = {
        val trimmed = draft.trim()
        if (trimmed.isNotEmpty()) {
            onSubmit(trimmed)
            draft = ""
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        modifier = modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.pill)
            .border(UntangleTheme.dimens.hairline, colors.borderStrong, UntangleTheme.shapes.pill)
            .padding(horizontal = UntangleTheme.dimens.space4, vertical = UntangleTheme.dimens.space3),
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
            tint = colors.inkSoft,
            modifier = Modifier.size(18.dp),
        )
        BasicTextField(
            value = draft,
            onValueChange = { draft = it },
            singleLine = true,
            textStyle = typography.body3.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (draft.isEmpty()) {
                    Text(text = "하위 작업 추가", color = colors.inkSoft, style = typography.body3)
                }
                inner()
            },
        )
    }
}

/** One row in the options sheet: hairline top divider + icon + label, press-shrink. */
@Composable
internal fun SheetOption(
    icon: ImageVector,
    label: String,
    iconTint: Color,
    textColor: Color,
    onClick: () -> Unit,
) {
    HorizontalDivider(
        thickness = UntangleTheme.dimens.hairline,
        color = UntangleTheme.colors.border,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScaleClickable(onClick = onClick)
            .padding(vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = UntangleTheme.typography.subtitle1,
            color = textColor,
        )
    }
}
