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
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.presentation.TodoContract
import kotlinx.coroutines.flow.first

/** 하위 작업 행의 사각 체크(Btn/Checkbox_b) 지름 — 상세 시트 전용(홈 카드의 원형 18과 구분). */
private val SubtaskCheckSize = 22.dp

/** 섹션 헤더·행의 20dp 글리프(+·연필·휴지통·⋯) 한 변. */
private val RowGlyphSize = 20.dp

/** 하위 작업 행 오버플로 버튼 한 변 — 헤더의 44 Box보다 작은 인라인 유틸 크기. */
private val RowMenuButtonSize = 28.dp

/**
 * Manual-add sheet (spec §4 + §4-C ③): title + the shared **controlled** [UntangleInputBar]
 * (core:ui, TEA-326) + a chip row [걸리는 시간][메모], and — once the [MemoToggleChip] is tapped —
 * a 메모 field revealed **at the bottom** (사용자 요청 #99/#100: quick-add stays quick; memo is
 * written below on demand). The title draft is hoisted **here** (the input bar is consumed
 * controlled — `value`/`onValueChange`). The optional 메모 stays unobtrusive — its raw text is
 * passed straight through; the use case normalises it (trim, blank → null).
 *
 * #138 changes:
 * - **우선순위 칩 제거** — the home list stopped bucketing by importance (#133 flat IA), so the app
 *   no longer has a user-facing priority. New todos are stored at the repository's fixed default;
 *   the `importance` column itself stays (mobile-agreed schema, the AI still writes it).
 * - **자동 키보드** — quick capture shouldn't need a second tap, so the sheet focuses its title
 *   field itself, and the content column carries `imePadding()` so the chips / 메모 field ride
 *   above the IME instead of hiding behind it.
 *
 * #145 changes (실기기 키보드 피드백):
 * - **키보드는 시트가 안착한 뒤에** — the focus request used to fire on the first frame (the shared
 *   bar's old `autoFocus`), so the IME animated *into* the sheet's enter animation and the sheet
 *   read as 시트 → 키보드 → 시트. The sheet now owns its [SheetState] and waits for
 *   `currentValue == Expanded` before focusing, making the order always [시트 상승] → [키보드 상승].
 * - **메모는 칩 행 위** (상세 시트와 같은 제목 → 메모 → 칩 순서) and tapping the [MemoToggleChip]
 *   moves the caret into the memo field — previously it only revealed the field, leaving the caret
 *   in the title so a second tap was needed.
 *
 * Send / IME inserts immediately (§2, zero latency, [onSubmit]) and closes the sheet.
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
    // #99/#100: memo is hidden by default (quick-add stays quick) and revealed by the
    // [MemoToggleChip] — since #145 the field appears **above** the chip row, matching the detail
    // sheet's 제목 → 메모 → 칩 order. Sheet-local visibility; the draft itself stays the consumer's,
    // so toggling the field off KEEPS any typed text (least surprising — it still submits).
    var memoVisible by rememberSaveable { mutableStateOf(false) }

    // #145: the sheet owns its state so it can tell when the enter animation has settled, and owns
    // both focus requesters so the caret can move between the two fields without a keyboard round trip.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val titleFocus = remember { FocusRequester() }
    val memoFocus = remember { FocusRequester() }
    // One-shot request set by the chip tap only. A LaunchedEffect keyed on memoVisible would also
    // fire when rememberSaveable restores `true` after process death and fight the title focus below.
    var pendingMemoFocus by remember { mutableStateOf(false) }

    LaunchedEffect(sheetState) {
        // Focus **after** the sheet lands (Hidden → Expanded; skipPartiallyExpanded leaves no third
        // value). Requesting on the first frame made the IME animate into the sheet's own animation.
        snapshotFlow { sheetState.currentValue }.first { it == SheetValue.Expanded }
        titleFocus.requestFocus()
    }
    LaunchedEffect(pendingMemoFocus) {
        if (pendingMemoFocus) {
            // Runs after the memo field is composed (the chip flipped memoVisible this frame).
            memoFocus.requestFocus()
            pendingMemoFocus = false
        }
    }

    UntangleBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.imePadding()) {
            Text(
                text = "다음은 뭘 해야 할까요?",
                style = UntangleTheme.typography.title2,
                color = colors.label.strong,
            )
            Spacer(Modifier.height(dimens.space4))

            // Controlled consumption (TEA-326 확장, coordinator-approved): the sheet owns the draft
            // so the estimate/memo picks submit alongside it; the caller clears on send (controlled
            // mode does not auto-clear).
            UntangleInputBar(
                value = titleDraft,
                onValueChange = { titleDraft = it },
                onSend = { title ->
                    onSubmit(title, minutesDraft, memoDraft)
                    titleDraft = ""
                    memoDraft = ""
                },
                placeholder = "할 일을 빠르게 적어보세요",
                focusRequester = titleFocus,
            )

            // 메모 필드 — [MemoToggleChip] 탭 시 **칩 행 위**에 노출(Figma TF/Memo 결·gray md box).
            // raw text passes through (the use case normalises trim·blank→null). Enter = 줄바꿈(#145).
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
                    focusRequester = memoFocus,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(dimens.space3))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                verticalArrangement = Arrangement.spacedBy(dimens.space2),
            ) {
                // Shared core:ui picker (domain-free). 우선순위 칩은 #138에서 제거 — 걸리는 시간만 남는다.
                EstimatePickerChip(
                    minutes = minutesDraft,
                    reflectValue = true,
                    onSelect = { minutesDraft = it },
                )
                // 메모 toggle (#99/#100): Active look once the field is shown OR a memo was already
                // typed (so a hidden-but-non-blank memo still reads as attached). #145: opening moves
                // the caret into the memo; closing hands it back to the title so the keyboard stays up
                // (letting focus die with the removed field would collapse the IME and re-grow the sheet).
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
 * Edit / detail sheet — the shared core:ui [UntangleDetailSheet] (#84 연장, 정본 `196:18938`).
 * The shell owns the header (inline title + ⋯ menu), the [⏰ 걸리는 시간] chip and the always-visible
 * inline 메모 field; this feature supplies the [UntangleDetailSheet] `headerMenu` slot
 * ([EditHeaderMenu]) and its `content` slot: the **하위 작업 섹션** ([SubtaskSection]) followed by
 * the full-width [할 일 쪼개기 / 더 쪼개기] button.
 *
 * #138 changes:
 * - **우선순위 제거** — the priority chip is gone from the shell (the home list stopped bucketing by
 *   importance in #133), so the sheet edits title / memo / 걸리는 시간 only.
 * - **하위 작업 재구성** — 미완료 rows → `+ 하위 작업 추가하기` → 완료 rows(취소선, 하단) with a
 *   "완료된 작업 숨기기" toggle; rows are renameable (제목 탭) and deletable (⋯ 메뉴).
 * - **[할 일 쪼개기] 하단 이동** — always shown (label becomes "더 쪼개기" once subtasks exist)
 *   instead of only appearing on a childless todo.
 * - **보관/삭제** — the ⋯ menu now archives *this* todo ("보관함으로 보내기", undoable through the
 *   home snackbar) instead of navigating to the archive page; 삭제 goes through a confirm dialog.
 *
 * Save model: **즉시 반영** (§2 zero-latency grammar) — every field change (title / memo / the
 * estimate pick) dispatches [TodoContract.Intent.UpdateDetails] with the sheet's full current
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
    completingIds: Set<String> = emptySet(),
) {
    val dimens = UntangleTheme.dimens

    var titleDraft by rememberSaveable(target.id) { mutableStateOf(target.title) }
    var memoDraft by rememberSaveable(target.id) { mutableStateOf(target.memo.orEmpty()) }
    var minutesDraft by rememberSaveable(target.id) { mutableStateOf(target.estimatedMinutes) }
    var confirmDelete by rememberSaveable(target.id) { mutableStateOf(false) }

    /**
     * 즉시 반영: push the whole current draft — a partial UPDATE, so status / sourceExcerpt /
     * parentId (and, since #138, importance) are preserved. A blank title falls back to the last
     * persisted [Todo.title] so clearing the field mid-edit still lets the sibling fields
     * (memo/estimate) persist instead of the whole update being vetoed and lost on close.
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
        // 빈 영역 탭 → 키보드 내림은 #145에서 셸(UntangleDetailSheet)로 올라갔다 — 헤더/메모/칩 영역까지
        // 함께 덮고 chat 카드 상세 시트도 같은 동작을 얻는다. 여기서는 중복으로 달지 않는다.
        Column {
            SubtaskSection(target = target, completingIds = completingIds, onIntent = onIntent)

            Spacer(Modifier.height(dimens.space5))

            // §5 (b), #84 / #116 C-3: closes this sheet and opens the Chat 쪼개기 overlay with this
            // todo as context (picker skipped). #138 moved it **below** the subtask section and made
            // it permanent — an already broken-down todo can still be split further ("더 쪼개기").
            UntangleButton(
                text = if (target.subtasks.isEmpty()) "할 일 쪼개기" else "더 쪼개기",
                onClick = { onIntent(TodoContract.Intent.SplitTodo) },
                role = UntangleButtonRole.Secondary,
                leadingIcon = UntangleIcons.Scissors,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Destructive confirm (#138 §F): a Dialog owns its own window, so it draws above this
        // ModalBottomSheet — unlike a snackbar, which the sheet window hides (#134 실측). That is
        // also why 삭제 confirms here instead of offering an undo snackbar.
        if (confirmDelete) {
            UntangleDialog(
                title = "할 일을 삭제할까요?",
                text = "삭제한 할 일은 되돌릴 수 없어요.",
                confirmLabel = "삭제",
                dismissLabel = "취소",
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
 * The edit sheet's header trailing slot (fed to [UntangleDetailSheet]'s `headerMenu`): the ⋯
 * overflow [UntangleIconButton] + its {할 일 쪼개기, 보관함으로 보내기, 삭제} [DropdownMenu] (each
 * with a 20dp leading icon). Screen-local — the shell owns the inline title.
 *
 * #138: the old "보관함" row **navigated to the archive page**, which read as "archive this todo"
 * but did something else entirely; it is replaced by the real
 * [TodoContract.Intent.ArchiveFromEdit] ("보관함으로 보내기", undoable through the home snackbar).
 * Reaching the archive *page* stays on the home ≡ menu. 삭제 is routed through [onDeleteRequest] so
 * the caller can confirm first.
 *
 * 메뉴를 열기 직전 키보드를 내린다(#138 §E — 드롭다운이 IME에 밀리지 않게). 포커스 핸들은 이 컴포저블
 * **안에서** 읽는다: 이 슬롯은 시트 window의 컴포지션에서 렌더되므로, 바깥에서 읽어 넘긴 핸들은 메인
 * window를 가리켜 아무 것도 하지 않는다(#145 실측).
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
        // A standalone utility overflow button in the detail-sheet header trailing slot → the
        // Btn/Icon 44×44 white rounded-square (Box); the Neutral style tints the glyph.
        UntangleIconButton(
            icon = UntangleIcons.MeatballHorizontal,
            onClick = {
                keyboardController?.hide()
                focusManager.clearFocus(force = true)
                menuOpen = true
            },
            contentDescription = "더 보기",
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
                text = { Text("할 일 쪼개기", style = typography.body1, color = colors.label.strong) },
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
                text = { Text("보관함으로 보내기", style = typography.body1, color = colors.label.strong) },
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
                text = { Text("삭제", style = typography.body1, color = colors.priorityHigh.strong) },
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
 * 하위 작업 섹션 (#138 — 사용자가 고른 두 시안의 혼합):
 *
 * ```
 * 하위 작업  🔗 2 / 5              완료된 작업 숨기기
 * ─────────────────────────────────────────────
 * ☐ 미완료 행                                  ⋯
 * +  하위 작업 추가하기
 * ☑ 완료 행 (취소선)                            ⋯
 * ```
 *
 * The rows are **partitioned in presentation** (미완료 먼저, 완료는 하단) rather than reordered in
 * storage — each group keeps its `sort_order` run order, so checking a row visually moves it to the
 * bottom without ever renumbering the table. The "완료된 작업 숨기기/보기" toggle is **sheet-local**
 * (`rememberSaveable` keyed by the parent id, default = 완료 보임): a viewing preference, not
 * persisted state. The `n / m` count comes from the shared presentation helper [progress].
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

    // Partition on the persisted flag only (#147): a row whose completion is still pending keeps
    // its place in 미완료 while rendering as done, and slides into 완료 when the commit lands.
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
            text = "하위 작업",
            style = typography.label2,
            color = colors.label.neutral,
        )
        if (progress != null) {
            // 🔗 n/m — the same chain count the home card meta row shows (#133).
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
                text = if (hideCompleted) "완료된 작업 보기" else "완료된 작업 숨기기",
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

    // key(id) is load-bearing (#147): a row that completes leaves 미완료 and its successor takes the
    // slot — without an identity that successor **inherits the checkbox animation state** and
    // flashes checked for a frame.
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
 * One subtask row of the detail sheet: a Btn/Checkbox_b 사각 체크 + 제목 + 우측 ⋯ 오버플로. Distinct
 * from the home card's inline [SubtaskRow] (round check, read-only) — here a row is fully editable
 * (#138):
 *
 * - **제목 탭 → 인라인 편집**: the title turns into a [BasicTextField] focused on the spot. IME
 *   `Done` drops focus, and losing focus **commits** (trimmed; unchanged or blank text is a no-op),
 *   so tapping elsewhere saves instead of silently discarding the edit.
 * - **⋯ → {수정, 삭제}**: 수정 enters that same inline edit; 삭제 removes the row immediately (soft
 *   delete). No confirm/undo on purpose — a snackbar would be hidden behind this sheet's own window
 *   (#134 실측) and re-adding a step costs one tap.
 *
 * The pre-#138 trailing `≡` drag handle is gone: reordering was never wired, so the affordance
 * promised something the row could not do.
 *
 * #157: AI 쪼개기가 채운 예상 시간이 있으면 제목과 ⋯ 사이에 **비대화형 텍스트**로 붙는다
 * ([SubtaskEstimateLabel] — 홈 카드 하위 행과 같은 표기). 탭 타깃이 아니므로 제목 인라인 편집과
 * ⋯ 메뉴는 그대로고, 제목은 계속 `weight(1f)`를 쥔다.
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
        // `|| completing` (#147): checked the moment it is tapped, before the deferred write lands.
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
                // Done only drops focus; the focus-loss handler below is the single commit path.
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

        // 예상 시간 (#157) — 읽기 전용. 인라인 편집 중에도 그대로 남는다(편집 대상이 제목뿐이라
        // 값이 사라졌다 돌아오지 않는다).
        subtask.estimatedMinutes?.let { minutes ->
            SubtaskEstimateLabel(minutes = minutes, done = done)
        }

        Box {
            var menuOpen by remember(subtask.id) { mutableStateOf(false) }
            UntangleIconButton(
                icon = UntangleIcons.MeatballHorizontal,
                onClick = {
                    focusManager.clearFocus()
                    menuOpen = true
                },
                contentDescription = "하위 작업 옵션",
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
                    text = { Text("수정", style = typography.body1, color = colors.label.strong) },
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
                    text = { Text("삭제", style = typography.body1, color = colors.priorityHigh.strong) },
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

/**
 * The "+ 하위 작업 추가하기" input (정본 196:18336 TF/Taskplus — a **plain** row, no border/pill,
 * no send button): a leading + glyph and a plain field; IME Done inserts immediately with `parentId`
 * and clears. Screen-internal on purpose — the 1-consumer shape (borderless, sendless) is this
 * sheet's own.
 *
 * #138: the field **keeps focus** after a submit so several steps can be typed in a row (the
 * keyboard no longer collapses between them).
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
            modifier = Modifier.size(RowGlyphSize),
        )
        BasicTextField(
            value = draft,
            onValueChange = { draft = it },
            singleLine = true,
            textStyle = typography.body2.copy(color = colors.label.normal),
            cursorBrush = SolidColor(colors.primary.normal),
            // Done inserts and clears **without** dropping focus (연속 추가) — the keyboard stays up
            // for the next step.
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
