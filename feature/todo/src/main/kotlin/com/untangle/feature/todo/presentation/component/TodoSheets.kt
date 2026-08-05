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

/** 하위 작업 행의 사각 체크(Btn/Checkbox_b) 지름 — 상세 시트 전용(홈 카드의 원형 18과 구분). */
private val SubtaskCheckSize = 22.dp

private val RowGlyphSize = 20.dp

/** 하위 작업 행 오버플로 버튼 한 변 — 헤더의 44 Box보다 작은 인라인 유틸 크기. */
private val RowMenuButtonSize = 28.dp

/**
 * 수동 추가 시트. 제목 draft는 여기서 hoist(공유 [UntangleInputBar]를 controlled로 소비 — 시간/메모
 * 픽과 함께 제출해야 한다). 메모는 기본 숨김 → [MemoToggleChip]으로 칩 행 **위**에 노출(상세 시트와
 * 같은 제목 → 메모 → 칩 순서). raw 메모는 그대로 넘긴다(trim·blank→null 정규화는 use case 소관).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddTodoSheet(
    onSubmit: (title: String, minutes: Int?, memo: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    var titleDraft by rememberSaveable { mutableStateOf("") }
    var memoDraft by rememberSaveable { mutableStateOf("") }
    var minutesDraft by rememberSaveable { mutableStateOf<Int?>(null) }
    // 필드를 접어도 입력값은 보존·제출된다(접었다 펴면 그대로인 쪽이 덜 놀랍다).
    var memoVisible by rememberSaveable { mutableStateOf(false) }

    // 시트가 자기 sheetState를 소유해야 진입 애니메이션 안착을 알 수 있다. 두 focus requester로 캐럿이 필드를 오간다.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val titleFocus = remember { FocusRequester() }
    val memoFocus = remember { FocusRequester() }
    // 칩 탭만 세우는 1회성 요청 — memoVisible 키의 LaunchedEffect였다면 프로세스 데스 복원 때도 발화해
    // 아래 제목 포커스와 경합한다.
    var pendingMemoFocus by remember { mutableStateOf(false) }

    LaunchedEffect(sheetState) {
        // 포커스는 시트 안착 후(Hidden → Expanded; skipPartiallyExpanded라 제3값 없음) — 첫 프레임에
        // 요청하면 IME가 시트 진입 애니메이션과 겹쳐 시트 → 키보드 → 시트로 출렁인다.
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

            // controlled 모드는 self-clear가 없어 전송 시 호출부가 비운다.
            UntangleInputBar(
                value = titleDraft,
                onValueChange = { titleDraft = it },
                onSend = { title ->
                    onSubmit(title, minutesDraft, memoDraft)
                    titleDraft = ""
                    memoDraft = ""
                },
                placeholder = stringResource(R.string.todo_add_sheet_title_placeholder),
                focusRequester = titleFocus,
            )

            // Enter = 줄바꿈 유지(사용자 결정 — 제목과 달리 IME Done 액션이 없다).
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
                // hasMemo: 숨긴 상태라도 입력값이 있으면 Active. 열면 캐럿을 메모로, 닫으면 제목으로 —
                // 사라진 필드와 함께 포커스를 죽이면 IME가 접혔다 다시 올라와 시트가 출렁인다.
                MemoToggleChip(
                    hasMemo = memoVisible || memoDraft.isNotBlank(),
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
 * 상세/편집 시트 — 공유 셸 [UntangleDetailSheet] 소비(정본 `196:18938`), 이 피처는 `headerMenu`와
 * `content`(하위 작업 섹션 + 쪼개기 버튼) 슬롯만 주입한다. 저장 모델 = 즉시 반영: 필드 변경마다 전체
 * draft로 [TodoContract.Intent.UpdateDetails]. draft는 시트 로컬(`rememberSaveable`, [target] id 키)
 * — Room 재방출이 하위 목록·체크는 갱신하되 입력 중 텍스트를 덮지 않는다.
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

    /**
     * 전체 draft를 미는 부분 UPDATE. 빈 제목은 마지막 저장 제목으로 폴백 — 제목을 지우던 중에도 형제
     * 필드(memo/시간)가 저장되고, 업데이트가 통째로 거부·유실되지 않는다.
     */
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
        // 정본 상세엔 제목 옆 완료 체크가 없음(완료 토글은 카드에서) — checked/onToggleChecked 미전달(null).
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

        // Dialog는 자체 window라 이 ModalBottomSheet 위에 그려진다 — 스낵바는 시트 window에 가려지므로,
        // 삭제가 실행취소 스낵바 대신 확인 다이얼로그를 쓰는 이유이기도 하다.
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
 * 상세 시트 헤더 ⋯ 오버플로 드롭다운. 메뉴를 열기 직전 키보드를 내린다(드롭다운이 IME에 밀리지 않게)
 * — 포커스 핸들은 이 컴포저블 **안에서** 읽는다: 이 슬롯은 시트 window의 컴포지션에서 렌더되므로,
 * 바깥에서 읽어 넘긴 핸들은 메인 window를 가리켜 아무 것도 하지 않는다.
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

/**
 * 하위 작업 섹션. 행은 **presentation에서 파티션**(미완료 → 추가 필드 → 완료 취소선 하단) — 저장
 * `sort_order`는 재번호화하지 않는다. "완료된 작업 숨기기/보기"는 시트 로컬 보기 설정(비영속).
 */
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

    // key(id)가 하는 일: 완료된 행이 미완료를 떠나면 다음 행이 슬롯을 물려받는데, identity가 없으면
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
 * 상세 시트 하위 행. 제목 탭 = 인라인 편집 — 커밋 경로는 **포커스 상실 하나**(IME Done은 포커스만
 * 내림; trim 후 빈 값·무변경 no-op — 다른 곳을 탭해도 편집이 조용히 버려지지 않는다). 삭제는
 * 확인·실행취소 없음 — 스낵바는 이 시트의 자체 window에 가려진다. [Subtask.estimatedMinutes]는
 * 그리지 않는다(사용자 결정) — 노출이 정해지면 매퍼가 아니라 이 렌더만 되살리면 된다.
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
        // 지연 커밋 대기 중이면 저장 전이라도 체크로 그린다.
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

/** "+ 하위 작업 추가하기"(정본 196:18336) — IME Done이 즉시 insert 후 비우되 **포커스는 유지**(연속 입력). */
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
