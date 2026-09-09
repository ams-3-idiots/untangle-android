package com.untangle.feature.todo.presentation.component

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxShape
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonShape
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.EstimatePickerChip
import com.untangle.core.ui.component.MemoToggleChip
import com.untangle.core.ui.component.UntangleDetailSheet
import com.untangle.core.ui.component.UntangleInputBar
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.presentation.TodoContract
import kotlinx.coroutines.flow.first

private val SubtaskCheckSize = 22.dp

private val RowGlyphSize = 20.dp

private val RowMenuButtonSize = 28.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddTodoSheet(
    onSubmit: (title: String, minutes: Int?, memo: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    var titleDraft by rememberSaveable { mutableStateOf("") }
    // 메모의 IME 조합 범위는 필드를 소유한 이 시트가 든다(제목 쪽은 UntangleInputBar가 든다).
    var memoDraft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var minutesDraft by rememberSaveable { mutableStateOf<Int?>(null) }
    var memoVisible by rememberSaveable { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val titleFocus = remember { FocusRequester() }
    val memoFocus = remember { FocusRequester() }
    // 칩 탭만 세우는 1회성 요청 — memoVisible 키의 LaunchedEffect였다면 프로세스 데스 복원 때도
    // 발화해 아래 제목 포커스와 경합한다.
    var pendingMemoFocus by remember { mutableStateOf(false) }

    LaunchedEffect(sheetState) {
        // 포커스는 시트 안착 후. 첫 프레임에 요청하면 IME가 진입 애니메이션과 겹쳐
        // 시트 → 키보드 → 시트로 출렁인다.
        snapshotFlow { sheetState.currentValue }.first { it == SheetValue.Expanded }
        titleFocus.requestFocus()
    }
    LaunchedEffect(pendingMemoFocus) {
        if (pendingMemoFocus) {
            memoFocus.requestFocus()
            pendingMemoFocus = false
        }
    }

    UntangleBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.imePadding()) {
            Text(
                text = stringResource(R.string.todo_add_sheet_title),
                style = UntangleTheme.typography.title2,
                color = colors.label.strong,
            )
            Spacer(Modifier.height(dimens.space4))

            // 제목 필드는 바가 소유해 제출 후 스스로 비우고 onValueChange로 알린다 —
            // 여기서 비워야 하는 것은 이 시트가 든 형제 필드(메모)뿐이다.
            UntangleInputBar(
                value = titleDraft,
                onValueChange = { titleDraft = it },
                onSend = { title ->
                    onSubmit(title, minutesDraft, memoDraft.text)
                    memoDraft = TextFieldValue()
                },
                placeholder = stringResource(R.string.todo_add_sheet_title_placeholder),
                focusRequester = titleFocus,
            )

            // 메모는 Enter = 줄바꿈 — 제목과 달리 IME Done 액션을 주지 않는다.
            if (memoVisible) {
                Spacer(Modifier.height(dimens.space2))
                UntangleTextField(
                    value = memoDraft,
                    onValueChange = { memoDraft = it },
                    placeholder = stringResource(R.string.todo_add_sheet_memo_placeholder),
                    textStyle = UntangleTheme.typography.body2.copy(color = colors.label.normal),
                    shape = UntangleTheme.shapes.md,
                    backgroundColor = colors.background.gray,
                    singleLine = false,
                    focusRequester = memoFocus,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(dimens.space3))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                verticalArrangement = Arrangement.spacedBy(dimens.space2),
            ) {
                EstimatePickerChip(
                    minutes = minutesDraft,
                    reflectValue = true,
                    onSelect = { minutesDraft = it },
                )
                // 접을 때 포커스를 제목으로 넘긴다 — 사라진 필드와 함께 포커스를 죽이면
                // IME가 접혔다 다시 올라와 시트가 출렁인다.
                MemoToggleChip(
                    hasMemo = memoVisible || memoDraft.text.isNotBlank(),
                    onClick = {
                        memoVisible = !memoVisible
                        if (memoVisible) pendingMemoFocus = true else titleFocus.requestFocus()
                    },
                )
            }
        }
    }
}

/**
 * draft를 시트 로컬로 두는 이유: Room 재방출이 하위 목록·체크는 갱신하되 입력 중 텍스트를 덮지
 * 않아야 한다. 저장은 필드 변경마다 즉시 반영이다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditTodoSheet(
    target: Todo,
    onIntent: (TodoContract.Intent) -> Unit,
    completingIds: Set<String> = emptySet(),
) {
    val dimens = UntangleTheme.dimens

    var titleDraft by rememberSaveable(target.id) { mutableStateOf(target.title) }
    var memoDraft by rememberSaveable(target.id) { mutableStateOf(target.memo.orEmpty()) }
    var minutesDraft by rememberSaveable(target.id) { mutableStateOf(target.estimatedMinutes) }
    var confirmDelete by rememberSaveable(target.id) { mutableStateOf(false) }

    /** 빈 제목은 마지막 저장 제목으로 폴백 — 제목을 지우던 중에도 형제 필드가 유실되지 않는다. */
    fun pushUpdate() = onIntent(
        TodoContract.Intent.UpdateDetails(
            id = target.id,
            title = titleDraft.ifBlank { target.title },
            memo = memoDraft,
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
        minutes = minutesDraft,
        onMinutesChange = {
            minutesDraft = it
            pushUpdate()
        },
        headerMenu = {
            EditHeaderMenu(
                onIntent = onIntent,
                onDeleteRequest = { confirmDelete = true },
            )
        },
    ) {
        // 빈 영역 탭 → 키보드 내림은 셸(UntangleDetailSheet)이 소유 — 여기 중복으로 달지 않는다.
        Column {
            SubtaskSection(target = target, completingIds = completingIds, onIntent = onIntent)

            Spacer(Modifier.height(dimens.space5))

            UntangleButton(
                text = if (target.subtasks.isEmpty()) {
                    stringResource(R.string.todo_detail_split_cta)
                } else {
                    stringResource(R.string.todo_detail_split_more_cta)
                },
                onClick = { onIntent(TodoContract.Intent.SplitTodo) },
                role = UntangleButtonRole.Secondary,
                leadingIcon = UntangleIcons.Scissors,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // 스낵바는 시트 window에 가려지고 Dialog는 자체 window라 시트 위에 그려진다 —
        // 삭제가 실행취소 대신 확인 다이얼로그를 쓰는 이유.
        if (confirmDelete) {
            UntangleDialog(
                title = stringResource(R.string.todo_delete_dialog_title),
                text = stringResource(R.string.todo_delete_dialog_body),
                confirmLabel = stringResource(R.string.todo_delete),
                dismissLabel = stringResource(R.string.todo_cancel),
                destructive = true,
                onConfirm = {
                    confirmDelete = false
                    onIntent(TodoContract.Intent.DeleteFromEdit)
                },
                onDismissRequest = { confirmDelete = false },
            )
        }
    }
}

/**
 * 포커스 핸들은 이 컴포저블 **안에서** 읽어야 한다 — 이 슬롯은 시트 window의 컴포지션에서
 * 렌더되므로 바깥에서 읽어 넘긴 핸들은 메인 window를 가리켜 아무 것도 하지 않는다.
 */
@Composable
private fun EditHeaderMenu(
    onIntent: (TodoContract.Intent) -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    Box {
        var menuOpen by remember { mutableStateOf(false) }
        UntangleIconButton(
            icon = UntangleIcons.MeatballHorizontal,
            onClick = {
                keyboardController?.hide()
                focusManager.clearFocus(force = true)
                menuOpen = true
            },
            contentDescription = stringResource(R.string.todo_detail_cd_more),
            style = UntangleIconButtonStyle.Neutral,
            shape = UntangleIconButtonShape.Box,
        )
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            shape = UntangleTheme.shapes.card,
            containerColor = colors.background.basic,
            tonalElevation = 0.dp,
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.todo_detail_split_cta),
                        style = typography.body1,
                        color = colors.label.strong,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = UntangleIcons.Scissors,
                        contentDescription = null,
                        tint = colors.label.neutral,
                        modifier = Modifier.size(RowGlyphSize),
                    )
                },
                onClick = {
                    menuOpen = false
                    onIntent(TodoContract.Intent.SplitTodo)
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.todo_detail_menu_archive),
                        style = typography.body1,
                        color = colors.label.strong,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = UntangleIcons.Box,
                        contentDescription = null,
                        tint = colors.label.neutral,
                        modifier = Modifier.size(RowGlyphSize),
                    )
                },
                onClick = {
                    menuOpen = false
                    onIntent(TodoContract.Intent.ArchiveFromEdit)
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.todo_delete),
                        style = typography.body1,
                        color = colors.priorityHigh.strong,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = UntangleIcons.Trash,
                        contentDescription = null,
                        tint = colors.priorityHigh.strong,
                        modifier = Modifier.size(RowGlyphSize),
                    )
                },
                onClick = {
                    menuOpen = false
                    onDeleteRequest()
                },
            )
        }
    }
}

/** 행 순서는 presentation 파티션일 뿐 — 저장된 `sort_order`를 재번호화하지 않는다. */
@Composable
private fun SubtaskSection(
    target: Todo,
    completingIds: Set<String>,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    val dimens = UntangleTheme.dimens

    // 파티션은 저장된 isDone만 본다 — 지연 커밋 대기 행은 완료 룩으로 제자리를 지키다 커밋 때 이동.
    val (pending, completed) = target.subtasks.partition { !it.isDone }
    val progress = target.subtasks.progress()
    var hideCompleted by rememberSaveable(target.id) { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.space1),
    ) {
        Text(
            text = stringResource(R.string.todo_detail_subtask_section),
            style = typography.label2,
            color = colors.label.neutral,
        )
        if (progress != null) {
            Icon(
                imageVector = UntangleIcons.Link,
                contentDescription = null,
                tint = colors.primary.normal,
                modifier = Modifier.size(dimens.space4),
            )
            Text(
                text = "${progress.done} / ${progress.total}",
                style = typography.label2,
                color = colors.primary.normal,
            )
        }
        Spacer(Modifier.weight(1f))
        if (completed.isNotEmpty()) {
            Text(
                text = if (hideCompleted) {
                    stringResource(R.string.todo_detail_show_completed)
                } else {
                    stringResource(R.string.todo_detail_hide_completed)
                },
                style = typography.label2,
                color = colors.label.alternative,
                modifier = Modifier
                    .pressScaleClickable(onClick = { hideCompleted = !hideCompleted })
                    .padding(vertical = dimens.space1),
            )
        }
    }
    HorizontalDivider(thickness = dimens.hairline, color = colors.line.light)
    Spacer(Modifier.height(dimens.space1))

    // key(id) 필수: 완료된 행이 목록을 떠나면 다음 행이 슬롯을 물려받는데, identity가 없으면
    // 체크박스 애니메이션 상태까지 상속해 한 프레임 체크된 채 번쩍인다.
    pending.forEach { subtask ->
        key(subtask.id) {
            DetailSubtaskRow(
                subtask = subtask,
                completing = subtask.id in completingIds,
                onIntent = onIntent,
            )
        }
    }

    AddSubtaskField(onSubmit = { title -> onIntent(TodoContract.Intent.AddSubtask(title)) })

    if (!hideCompleted) {
        completed.forEach { subtask ->
            key(subtask.id) {
                DetailSubtaskRow(subtask = subtask, completing = false, onIntent = onIntent)
            }
        }
    }
}

/**
 * 하위 행 삭제에 확인·실행취소가 없는 이유: 스낵바가 이 시트의 자체 window에 가려진다.
 * [Subtask.estimatedMinutes]는 의도적으로 그리지 않는다 — 노출이 정해지면 이 렌더만 되살리면 된다.
 */
@Composable
private fun DetailSubtaskRow(
    subtask: Subtask,
    completing: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    val dimens = UntangleTheme.dimens
    val focusManager = LocalFocusManager.current

    var editing by remember(subtask.id) { mutableStateOf(false) }
    var draft by remember(subtask.id) { mutableStateOf(subtask.title) }
    var hadFocus by remember(subtask.id) { mutableStateOf(false) }
    val focusRequester = remember(subtask.id) { FocusRequester() }

    fun startEditing() {
        draft = subtask.title
        editing = true
    }

    fun commit() {
        if (!editing) return
        editing = false
        hadFocus = false
        val trimmed = draft.trim()
        if (trimmed.isNotEmpty() && trimmed != subtask.title) {
            onIntent(TodoContract.Intent.UpdateSubtaskTitle(subtask.id, trimmed))
        }
    }

    LaunchedEffect(editing) {
        if (editing) focusRequester.requestFocus()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.space2),
    ) {
        val done = subtask.isDone || completing
        UntangleCheckbox(
            checked = done,
            onToggle = { onIntent(TodoContract.Intent.ToggleSubtask(subtask)) },
            size = SubtaskCheckSize,
            shape = UntangleCheckboxShape.Box,
        )

        if (editing) {
            BasicTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                textStyle = typography.body2.copy(color = colors.label.normal),
                cursorBrush = SolidColor(colors.primary.normal),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                // Done은 포커스만 내린다 — 커밋 경로는 아래 focus-loss 핸들러 하나다.
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onFocusChanged { state ->
                        if (state.isFocused) hadFocus = true else if (hadFocus) commit()
                    },
            )
        } else {
            Text(
                text = subtask.title,
                style = if (done) {
                    typography.body2.copy(color = colors.label.neutral, textDecoration = TextDecoration.LineThrough)
                } else {
                    typography.body2.copy(color = colors.label.normal)
                },
                modifier = Modifier
                    .weight(1f)
                    .pressScaleClickable(onClick = { startEditing() }),
            )
        }

        Box {
            var menuOpen by remember(subtask.id) { mutableStateOf(false) }
            UntangleIconButton(
                icon = UntangleIcons.MeatballHorizontal,
                onClick = {
                    focusManager.clearFocus()
                    menuOpen = true
                },
                contentDescription = stringResource(R.string.todo_subtask_cd_options),
                style = UntangleIconButtonStyle.Plain,
                size = RowMenuButtonSize,
            )
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                shape = UntangleTheme.shapes.card,
                containerColor = colors.background.basic,
                tonalElevation = 0.dp,
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.todo_edit),
                            style = typography.body1,
                            color = colors.label.strong,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = UntangleIcons.Pen,
                            contentDescription = null,
                            tint = colors.label.neutral,
                            modifier = Modifier.size(RowGlyphSize),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        startEditing()
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.todo_delete),
                            style = typography.body1,
                            color = colors.priorityHigh.strong,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = UntangleIcons.Trash,
                            contentDescription = null,
                            tint = colors.priorityHigh.strong,
                            modifier = Modifier.size(RowGlyphSize),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onIntent(TodoContract.Intent.DeleteSubtask(subtask.id))
                    },
                )
            }
        }
    }
}

/** IME Done은 insert 후 필드를 비우되 **포커스는 유지**한다(연속 입력). */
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
            modifier = Modifier.size(RowGlyphSize),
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
                    Text(
                        text = stringResource(R.string.todo_subtask_add_placeholder),
                        color = colors.label.assistive,
                        style = typography.body2,
                    )
                }
                inner()
            },
        )
    }
}
