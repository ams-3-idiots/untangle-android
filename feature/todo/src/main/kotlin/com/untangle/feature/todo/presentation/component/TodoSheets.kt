package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.untangle.core.common.model.Importance
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxShape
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
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.presentation.TodoContract

/**
 * Manual-add sheet (spec §4 + §4-C ③): title + the shared **controlled** [UntangleInputBar]
 * (core:ui, TEA-326) + a chip row [우선순위][걸리는 시간][메모][⋯], and — once the [MemoToggleChip]
 * is tapped — a 메모 field revealed **at the bottom** (사용자 요청 #99/#100: quick-add stays quick;
 * memo is written below on demand). The title draft is hoisted **here** (the input bar is consumed
 * controlled — `value`/`onValueChange`) so the [⋯] chip can read it: with a non-blank draft it
 * inserts immediately (with the picked importance/estimate + memo) and hands off to that new todo's
 * edit sheet ([onAddThenEdit] → [TodoContract.Intent.AddThenEdit]); a blank draft is ignored. The
 * optional 메모 stays unobtrusive — its raw text is passed straight through; the use case normalises
 * it (trim, blank → null). The 우선순위/걸리는 시간 chips are the shared **domain-free** core:ui
 * pickers ([PriorityPickerChip]/[EstimatePickerChip]) — the shared [Importance] (core:common, #110)
 * is passed straight to/from them (no bridge). The importance pick starts at [Importance.LOW]
 * (미지정 기본 Low, #99/#100 — the chip shows "낮음"); the estimate pick stays sheet-local
 * (`Int?`, null = none on submit). Send / IME inserts immediately (§2, zero latency, [onSubmit])
 * and closes the sheet.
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
    // Initial LOW (미지정 기본 Low, #99/#100/#110): the picker chip reflects "낮음" from the start;
    // the submit `?: LOW` fallback below is kept for safety though the pick can no longer be null.
    var importanceDraft by rememberSaveable { mutableStateOf<Importance?>(Importance.LOW) }
    var minutesDraft by rememberSaveable { mutableStateOf<Int?>(null) }
    // #99/#100: memo is hidden by default (quick-add stays quick) and revealed by the [MemoToggleChip]
    // in the chip row — the field then appears **below** the chip row (사용자 요청 "메모 누르면 하단에서
    // 작성"). Sheet-local visibility; the draft itself stays the consumer's, so toggling the field off
    // KEEPS any typed text (least surprising — it still submits, and re-opening restores it).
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
                onSubmit(title, importanceDraft ?: Importance.LOW, minutesDraft, memoDraft)
                titleDraft = ""
                memoDraft = ""
            },
            placeholder = "할 일을 빠르게 적어보세요",
        )
        Spacer(Modifier.height(dimens.space3))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(dimens.space2),
            verticalArrangement = Arrangement.spacedBy(dimens.space2),
        ) {
            // Shared core:ui pickers (domain-free) — the shared Importance passes straight through
            // (no bridge, #110): the picker's onSelect yields an Importance directly.
            PriorityPickerChip(
                priority = importanceDraft,
                reflectValue = true,
                onSelect = { importanceDraft = it },
            )
            EstimatePickerChip(
                minutes = minutesDraft,
                reflectValue = true,
                onSelect = { minutesDraft = it },
            )
            // 메모 toggle (#99/#100): Active look once the field is shown OR a memo was already typed
            // (so a hidden-but-non-blank memo still reads as attached). Tap toggles the bottom field.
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
                        onAddThenEdit(title, importanceDraft ?: Importance.LOW, minutesDraft, memoDraft)
                        titleDraft = ""
                        memoDraft = ""
                    }
                },
                style = UntangleChipStyle.Neutral,
            )
        }

        // 메모 필드 — [MemoToggleChip] 탭 시 하단에서 노출(Figma TF/Memo 결·gray md box). raw text passes
        // through (use case normalises trim·blank→null).
        if (memoVisible) {
            Spacer(Modifier.height(dimens.space2))
            UntangleTextField(
                value = memoDraft,
                onValueChange = { memoDraft = it },
                placeholder = "메모 (선택)",
                textStyle = UntangleTheme.typography.body2.copy(color = colors.label.normal),
                shape = UntangleTheme.shapes.md,
                backgroundColor = colors.background.gray,
                singleLine = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Long-press options sheet (spec §3 + §4-B ③): the todo title, then the three actions —
 * 수정 / 나중으로 / 삭제. 수정 hands off to the edit sheet ([EditTodoSheet]).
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
 * Edit / detail sheet (Figma 정본 재정합 `196:18938`, #99/#100) — the shared core:ui
 * [UntangleDetailSheet] (#84 연장). The shell owns the header (inline title + ⋯ menu — the mockup
 * has no X and no title-side checkbox, so `checked` is left null; 완료 토글은 카드에서), the
 * [⚑ 우선순위][⏰ 걸리는 시간] chip row (now **reflecting the current value** — ⚑배지형), and the
 * always-visible inline 메모 field with its "메모" label. The feature supplies the
 * [UntangleDetailSheet.headerMenu] slot (⋯ {나중으로, 삭제}) and the [UntangleDetailSheet.content]
 * slot: the full-width lavender [할 일 쪼개기] button (kept — not in the mockup but a core entry to
 * the Chat 쪼개기 overlay) + the **하위 작업 섹션** rebuilt to the mockup — a "하위 작업" label with a
 * right-aligned "n / m" count over a hairline divider, the plain "+ 하위 작업 추가하기" row, then the
 * subtask rows ([DetailSubtaskRow]: a Btn/Checkbox_b square check + title + a trailing drag handle).
 * The shared [Importance] (core:common, #110) is passed straight to/from the shell's priority
 * dropdown — no bridge.
 *
 * Save model: **즉시 반영** (§2 zero-latency grammar) — every field change (title / memo / the two
 * dropdown picks) dispatches [TodoContract.Intent.UpdateDetails] with the sheet's full current
 * draft. Drafts are sheet-local (`rememberSaveable` keyed by [target] id) so Room re-emissions
 * refresh the subtask list/check states without ever clobbering in-progress typing. A blank title
 * falls back to the last persisted [target] title so clearing the field mid-edit still lets the
 * sibling fields persist. Tall sheets scroll internally (the shell's `verticalScroll`) and the
 * sheet is `skipPartiallyExpanded` — many subtasks no longer clip on small phones.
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
        priority = importanceDraft,
        onPriorityChange = {
            importanceDraft = it
            pushUpdate()
        },
        minutes = minutesDraft,
        onMinutesChange = {
            minutesDraft = it
            pushUpdate()
        },
        // 정본 상세엔 제목 옆 완료 체크가 없음(완료 토글은 카드에서) — checked/onToggleChecked 미전달(null).
        headerMenu = { EditHeaderMenu(onIntent = onIntent) },
    ) {
        // §5 (b), #84: [할 일 쪼개기] — full-width lavender (Solid/Secondary): closes this sheet and
        // opens the Chat 쪼개기 overlay with this todo as context (picker skipped). Not drawn in the
        // 196:18938 mockup, but kept — it is a core entry to the AI split flow.
        UntangleButton(
            text = "할 일 쪼개기",
            onClick = { onIntent(TodoContract.Intent.SplitTodo) },
            role = UntangleButtonRole.Secondary,
            leadingIcon = UntangleIcons.Scissors,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(dimens.space5))

        // 하위 작업 섹션 (정본 196:18938): "하위 작업" 라벨 + 우측 "n / m" 위에 hairline divider →
        // 평면 "+ 하위 작업 추가하기" 행 → 체크(사각)+드래그핸들 하위 작업 행 리스트.
        val doneCount = target.subtasks.count { it.isDone }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = dimens.space2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "하위 작업",
                style = typography.label2,
                color = colors.label.neutral,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$doneCount / ${target.subtasks.size}",
                style = typography.label2,
                color = colors.label.alternative,
            )
        }
        HorizontalDivider(thickness = dimens.hairline, color = colors.line.light)
        Spacer(Modifier.height(dimens.space1))

        AddSubtaskField(onSubmit = { title -> onIntent(TodoContract.Intent.AddSubtask(title)) })

        if (target.subtasks.isNotEmpty()) {
            Column {
                target.subtasks.forEach { subtask ->
                    DetailSubtaskRow(
                        subtask = subtask,
                        onToggle = { onIntent(TodoContract.Intent.ToggleSubtask(subtask)) },
                    )
                }
            }
        }
    }
}

/**
 * The edit sheet's header trailing slot (fed to [UntangleDetailSheet.headerMenu]): the ⋯ overflow
 * [UntangleIconButton] + its {나중으로, 삭제} [DropdownMenu]. Screen-local — the shell owns the
 * inline title; this re-surfaces the two destructive actions (정본 196:18938 우측 ⋯).
 */
@Composable
private fun EditHeaderMenu(
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    Box {
        var menuOpen by remember { mutableStateOf(false) }
        // A standalone utility overflow button in the detail-sheet header trailing slot → the
        // Btn/Icon 44×44 white rounded-square (Box); the Neutral style tints the glyph.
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
 * One subtask row of the detail sheet (정본 196:18938 — Btn/Checkbox_b 사각 체크 + 제목 + 우측
 * 드래그핸들 ≡). Distinct from the home card's inline [SubtaskRow] (round `UntangleCheckRow`): the
 * detail sheet uses the square (Box) check and shows a trailing drag handle. The handle is a canon
 * visual only — subtask reordering is not wired yet (out of scope), so it does not drag.
 */
@Composable
private fun DetailSubtaskRow(
    subtask: Subtask,
    onToggle: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = UntangleTheme.dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
    ) {
        UntangleCheckbox(
            checked = subtask.isDone,
            onToggle = onToggle,
            size = 22.dp,
            shape = UntangleCheckboxShape.Box,
        )
        Text(
            text = subtask.title,
            style = if (subtask.isDone) {
                typography.body2.copy(color = colors.label.neutral, textDecoration = TextDecoration.LineThrough)
            } else {
                typography.body2.copy(color = colors.label.normal)
            },
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = UntangleIcons.Handle,
            contentDescription = null,
            tint = colors.label.assistive,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * The "+ 하위 작업 추가하기" input (정본 196:18336 TF/Taskplus — a **plain** row, no border/pill,
 * no send button): a leading + glyph and a plain field; IME Done inserts immediately with `parentId`
 * and clears. Screen-internal on purpose — the 1-consumer shape (borderless, sendless) is this
 * sheet's own.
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
            .padding(vertical = UntangleTheme.dimens.space2),
    ) {
        Icon(
            imageVector = UntangleIcons.Plus,
            contentDescription = null,
            tint = colors.label.assistive,
            modifier = Modifier.size(20.dp),
        )
        BasicTextField(
            value = draft,
            onValueChange = { draft = it },
            singleLine = true,
            textStyle = typography.body2.copy(color = colors.label.normal),
            cursorBrush = SolidColor(colors.primary.normal),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (draft.isEmpty()) {
                    Text(text = "하위 작업 추가하기", color = colors.label.assistive, style = typography.body2)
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
