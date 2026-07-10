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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonShape
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.EstimatePickerChip
import com.untangle.core.ui.component.MemoToggleChip
import com.untangle.core.ui.component.PriorityPickerChip
import com.untangle.core.ui.component.UntangleDetailSheet
import com.untangle.core.ui.component.UntangleInputBar
import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.presentation.TodoContract

/**
 * Manual-add sheet (spec §4 + §4-C ③): title + the shared **controlled** [UntangleInputBar]
 * (core:ui, TEA-326) + an optional 메모 field + a chip row [우선순위][걸리는 시간][⋯]. The title
 * draft is hoisted **here** (the input bar is consumed controlled — `value`/`onValueChange`) so the
 * [⋯] chip can read it: with a non-blank draft it inserts immediately (with the picked importance/
 * estimate + memo) and hands off to that new todo's edit sheet ([onAddThenEdit] →
 * [TodoContract.Intent.AddThenEdit]); a blank draft is ignored. The optional 메모 stays unobtrusive
 * (quick-add stays quick) — its raw text is passed straight through; the use case normalises it
 * (trim, blank → null). The 우선순위/걸리는 시간 chips are the shared **domain-free** core:ui
 * pickers ([PriorityPickerChip]/[EstimatePickerChip], #84 연장): the feature maps its own
 * [Importance] ↔ `PriorityLevel` at the call site ([toPriorityLevel]/[toImportance]). Their picks
 * are sheet-local (`Importance?`/`Int?`, null = untouched → MEDIUM/none on submit). Send / IME
 * inserts immediately (§2, zero latency, [onSubmit]) and closes the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddTodoSheet(
    onSubmit: (title: String, importance: Importance, minutes: Int?, memo: String?) -> Unit,
    onAddThenEdit: (title: String, importance: Importance, minutes: Int?, memo: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    var titleDraft by rememberSaveable { mutableStateOf("") }
    var memoDraft by rememberSaveable { mutableStateOf("") }
    var importanceDraft by rememberSaveable { mutableStateOf<Importance?>(null) }
    var minutesDraft by rememberSaveable { mutableStateOf<Int?>(null) }
    // §4 + #99: memo is hidden by default (quick-add stays quick) and revealed by the [MemoToggleChip]
    // in the chip row. Sheet-local visibility; the draft itself stays the consumer's, so toggling the
    // field off KEEPS any typed text (least surprising — it still submits, and re-opening restores it).
    var memoVisible by rememberSaveable { mutableStateOf(false) }

    UntangleBottomSheet(onDismissRequest = onDismiss) {
        Text(
            text = "다음은 뭘 해야 할까요?",
            style = UntangleTheme.typography.title2,
            color = colors.label.strong,
        )
        Spacer(Modifier.height(dimens.space4))

        // Controlled consumption (TEA-326 확장, coordinator-approved): the sheet owns the draft so
        // [⋯] can read it; the caller clears on send (controlled mode does not auto-clear).
        UntangleInputBar(
            value = titleDraft,
            onValueChange = { titleDraft = it },
            onSend = { title ->
                onSubmit(title, importanceDraft ?: Importance.MEDIUM, minutesDraft, memoDraft)
                titleDraft = ""
                memoDraft = ""
            },
            placeholder = "할 일을 빠르게 적어보세요",
        )

        // Optional 메모 — hidden until the [MemoToggleChip] reveals it; unobtrusive multiline field,
        // raw text passes through (use case normalises).
        if (memoVisible) {
            Spacer(Modifier.height(dimens.space2))
            UntangleTextField(
                value = memoDraft,
                onValueChange = { memoDraft = it },
                placeholder = "메모 (선택)",
                singleLine = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(dimens.space3))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(dimens.space2),
            verticalArrangement = Arrangement.spacedBy(dimens.space2),
        ) {
            // Shared core:ui pickers (domain-free): map Importance ↔ PriorityLevel at the call site.
            PriorityPickerChip(
                priority = importanceDraft?.toPriorityLevel(),
                reflectValue = true,
                onSelect = { importanceDraft = it.toImportance() },
            )
            EstimatePickerChip(
                minutes = minutesDraft,
                reflectValue = true,
                onSelect = { minutesDraft = it },
            )
            // 메모 toggle (#99): Active look once the field is shown OR a memo was already typed
            // (so a hidden-but-non-blank memo still reads as attached). Tap toggles the field.
            MemoToggleChip(
                hasMemo = memoVisible || memoDraft.isNotBlank(),
                onClick = { memoVisible = !memoVisible },
            )
            // [⋯] — insert the current draft immediately + hand off to its edit sheet (§4-C ③).
            // Blank draft is ignored (mirrors the input bar's blank-submit filter).
            UntangleChip(
                text = "⋯",
                onClick = {
                    val title = titleDraft.trim()
                    if (title.isNotEmpty()) {
                        onAddThenEdit(title, importanceDraft ?: Importance.MEDIUM, minutesDraft, memoDraft)
                        titleDraft = ""
                        memoDraft = ""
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
            color = colors.label.strong,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space3))

        SheetOption(
            icon = UntangleIcons.Pen,
            label = "수정",
            iconTint = colors.label.strong,
            textColor = colors.label.strong,
            onClick = { onIntent(TodoContract.Intent.EditTarget) },
        )
        SheetOption(
            icon = UntangleIcons.Box,
            label = "나중으로",
            iconTint = colors.label.strong,
            textColor = colors.label.strong,
            onClick = { onIntent(TodoContract.Intent.ArchiveTarget) },
        )
        SheetOption(
            icon = UntangleIcons.Trash,
            label = "삭제",
            iconTint = colors.priorityHigh.strong,
            textColor = colors.priorityHigh.strong,
            onClick = { onIntent(TodoContract.Intent.DeleteTarget) },
        )
    }
}

/**
 * Edit sheet (§4-B ③ + §4-C ② re-composition, [사진3]) — now the shared core:ui [UntangleDetailSheet]
 * (#84 연장): the header X (built into the shell), an importance-tinted check + inline title editor,
 * an always-visible inline 메모 field, and the chip row [⚑ 우선순위][⏰ 걸리는 시간] all come from the
 * shell; the feature supplies the [UntangleDetailSheet.headerMenu] slot (⋯ {나중으로, 삭제}) and the
 * [UntangleDetailSheet.content] slot (the full-width lavender [할 일 쪼개기] button + the 하위 작업
 * section — same [SubtaskRow] as the card's inline expand + an add field inserting immediately with
 * `parentId`). The check-circle tint and both picker dropdowns map [Importance] ↔ `PriorityLevel`
 * via [toPriorityLevel]/[toImportance]. The mockup's 미리 알림·태그 stay excluded — no such fields
 * in the §0.3 schema.
 *
 * Save model: **즉시 반영** (§2 zero-latency grammar) — every field change (title / memo / the two
 * dropdown picks) dispatches [TodoContract.Intent.UpdateDetails] with the sheet's full current
 * draft; the header X just closes. Drafts are sheet-local (`rememberSaveable` keyed by [target] id)
 * so Room re-emissions refresh the subtask list/check states without ever clobbering in-progress
 * typing. A blank title falls back to the last persisted [target] title so clearing the field
 * mid-edit still lets the sibling fields persist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditTodoSheet(
    target: Todo,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    val colors = UntangleTheme.colors

    var titleDraft by rememberSaveable(target.id) { mutableStateOf(target.title) }
    var memoDraft by rememberSaveable(target.id) { mutableStateOf(target.memo.orEmpty()) }
    var importanceDraft by rememberSaveable(target.id) { mutableStateOf(target.importance) }
    var minutesDraft by rememberSaveable(target.id) { mutableStateOf(target.estimatedMinutes) }

    /**
     * 즉시 반영: push the whole current draft — partial UPDATE, status/sourceExcerpt/parentId preserved.
     * A blank title falls back to the last persisted [target.title] so clearing the field mid-edit
     * still lets the sibling fields (memo/importance/estimate) persist instead of the whole update
     * being vetoed and lost on close.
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

    UntangleDetailSheet(
        onDismissRequest = { onIntent(TodoContract.Intent.CloseEdit) },
        title = titleDraft,
        onTitleChange = {
            titleDraft = it
            pushUpdate()
        },
        memo = memoDraft,
        onMemoChange = {
            memoDraft = it
            pushUpdate()
        },
        priority = importanceDraft.toPriorityLevel(),
        onPriorityChange = {
            importanceDraft = it.toImportance()
            pushUpdate()
        },
        minutes = minutesDraft,
        onMinutesChange = {
            minutesDraft = it
            pushUpdate()
        },
        checked = target.status == TaskStatus.DONE,
        onToggleChecked = { onIntent(TodoContract.Intent.ToggleDone(target)) },
        headerMenu = { EditHeaderMenu(onIntent = onIntent) },
    ) {
        // §5 (b), #84: [할 일 쪼개기] — full-width lavender (Solid/Secondary): closes this sheet and
        // opens the Chat 쪼개기 overlay with this todo as context (picker skipped). The AI breakdown
        // is still a scripted mock, but committed steps persist as real subtasks.
        UntangleButton(
            text = "할 일 쪼개기",
            onClick = { onIntent(TodoContract.Intent.SplitTodo) },
            role = UntangleButtonRole.Secondary,
            leadingIcon = UntangleIcons.Scissors,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(dimens.space5))

        // 하위 작업 — same row component as the card's inline expand (§4-B ②/③ 공유).
        Text(
            text = "하위 작업",
            style = typography.subtitle1,
            color = colors.label.strong,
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

/**
 * The edit sheet's header trailing slot (fed to [UntangleDetailSheet.headerMenu]): the ⋯ overflow
 * [UntangleIconButton] + its {나중으로, 삭제} [DropdownMenu]. Screen-local — the shell owns the
 * header X (close); this only re-surfaces the two destructive actions.
 */
@Composable
private fun EditHeaderMenu(
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    Box {
        var menuOpen by remember { mutableStateOf(false) }
        // #99 (Task 5): a standalone utility overflow button in the detail-sheet header trailing
        // slot → the Btn/Icon 44×44 white rounded-square (Box); the Neutral style tints the glyph.
        UntangleIconButton(
            icon = UntangleIcons.MeatballHorizontal,
            onClick = { menuOpen = true },
            contentDescription = "더 보기",
            style = UntangleIconButtonStyle.Neutral,
            shape = UntangleIconButtonShape.Box,
        )
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            modifier = Modifier.background(colors.background.basic),
        ) {
            DropdownMenuItem(
                text = { Text("나중으로", style = typography.body1, color = colors.label.strong) },
                onClick = {
                    menuOpen = false
                    onIntent(TodoContract.Intent.ArchiveFromEdit)
                },
            )
            DropdownMenuItem(
                text = { Text("삭제", style = typography.body1, color = colors.priorityHigh.strong) },
                onClick = {
                    menuOpen = false
                    onIntent(TodoContract.Intent.DeleteFromEdit)
                },
            )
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
            .border(UntangleTheme.dimens.hairline, colors.label.assistive, UntangleTheme.shapes.pill)
            .padding(horizontal = UntangleTheme.dimens.space4, vertical = UntangleTheme.dimens.space3),
    ) {
        Icon(
            imageVector = UntangleIcons.Plus,
            contentDescription = null,
            tint = colors.label.neutral,
            modifier = Modifier.size(18.dp),
        )
        BasicTextField(
            value = draft,
            onValueChange = { draft = it },
            singleLine = true,
            textStyle = typography.body3.copy(color = colors.label.strong),
            cursorBrush = SolidColor(colors.primary.normal),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (draft.isEmpty()) {
                    Text(text = "하위 작업 추가", color = colors.label.neutral, style = typography.body3)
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
