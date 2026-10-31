package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxShape
import com.untangle.core.designsystem.component.UntangleCheckboxSize
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableColumn

@Immutable
data class EditSheetSubtask(
    val id: String,
    val title: String,
    val isDone: Boolean,
    val focusedSeconds: Int = 0,
    val canDelete: Boolean = true,
)

/**
 * 날짜·시작 시각·알림 줄. [day]는 날짜 시트가 처음 고른 날(null이면 날짜 없이 연다)이고, 줄에 보일 글은 [dayLabel]이다.
 * [onClear]는 날짜 시트의 "없음"이다(`DateSheet` 참고).
 */
class EditSheetSchedule(
    val day: LocalDate?,
    val dayLabel: String,
    val today: LocalDate,
    val startTime: LocalTime?,
    val remindBeforeMinutes: Int?,
    val remindAt: LocalTime?,
    val onChange: (day: LocalDate, startTime: LocalTime?, remindBeforeMinutes: Int?) -> Unit,
    val onStartTimeChange: (LocalTime?) -> Unit,
    val onReminderChange: (Int?) -> Unit,
    val onClear: (() -> Unit)? = null,
)

/** 정본 733:12338 기준 시트 높이 / 화면 높이. */
private const val SHEET_HEIGHT_RATIO = 0.95f

private val CardPaddingH: Dp
    @Composable get() = UntangleTheme.dimens.space5

private val CircleButtonSize = 44.dp

private val SubtaskCheckSize = 22.dp

private val StartTimerButtonHeight = 44.dp

private const val ESTIMATE_MAX_HOURS = 12
private const val ESTIMATE_MIN_MINUTES = 5

private val FloatingButtonClearance = 136.dp

/**
 * `verticalScroll`은 소비하지 못한 잔여 delta를 부모(`ModalBottomSheet`)로 넘기는 게 기본이라, 콘텐츠
 * 끝에 닿은 채로 더 끌면 시트가 그 delta를 먹고 오르내린다 — 스크롤 영역에서 올라온 잔여는 여기서
 * 삼키고, 스와이프로 닫는 경로는 헤더 드래그에 남긴다.
 */
private val ScrollResidueGuard = object : NestedScrollConnection {

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = available

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

/**
 * 할 일·계획·채팅의 「할 일 수정」 시트(Figma `733:12338`). 초안은 호출부가 쥐고, 이 시트는 그리기와 닫힘 순서만 맡는다.
 * 완료 체크·쪼개기·삭제·작업 시작은 콜백이 null이면, 일정 줄은 [schedule]이 null이면 그리지 않는다.
 *
 * [onRequestClose]·[onSave]·[onDiscard]·[onDelete]는 시트가 내려간 뒤에 부르고, [onSplit]·[onStartTimer]는 바로 부른다. 단, 고친 값이 있는 채 닫기를 누르거나
 * 스와이프로 내렸을 때의 [onRequestClose]는 바로 부른다 — 호출부가 [isDiscardDialogVisible]을 세우면 시트가 다시 올라온다.
 *
 * 셸이 `UntangleBottomSheet`이 아닌 이유: 이 시트는 회색 바닥 + 드래그 핸들 없는 84dp 헤더라
 * 그 아톰의 스펙(흰 바닥·핸들·좌우 22dp 패딩)과 겹치는 부분이 없다.
 *
 * @param subtasks 그릴 순서 그대로 받는다.
 * @param onReorderSubtasks 행을 길게 눌러 끌어 놓으면 놓은 뒤의 순서(id)로 부른다.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditSheet(
    title: String,
    onTitleChange: (String) -> Unit,
    estimatedMinutes: Int?,
    onEstimateChange: (Int?) -> Unit,
    subtasks: List<EditSheetSubtask>,
    onAddSubtask: (String) -> Unit,
    onRenameSubtask: (id: String, title: String) -> Unit,
    onToggleSubtask: (id: String) -> Unit,
    onDeleteSubtask: (id: String) -> Unit,
    onReorderSubtasks: (ids: List<String>) -> Unit,
    memo: String,
    onMemoChange: (String) -> Unit,
    isDirty: Boolean,
    isDiscardDialogVisible: Boolean,
    onRequestClose: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    isDone: Boolean = false,
    onToggleDone: (() -> Unit)? = null,
    schedule: EditSheetSchedule? = null,
    focusedSeconds: Int = 0,
    onSplit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onStartTimer: (() -> Unit)? = null,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // 먼저 알리면 초안이 사라지며 컴포저블이 걷어져 시트가 애니메이션 없이 없어진다 —
    // 내려가는 애니메이션이 끝난 뒤에 알린다.
    fun slideOutThen(notify: () -> Unit) {
        scope.launch {
            sheetState.hide()
            notify()
        }
    }

    // 스와이프 dismiss는 시트를 끝까지 내린 뒤에야 onDismissRequest를 부른다 — 되돌릴 값이 있어
    // 닫히지 않고 확인만 뜨는 경로에서 시트를 다시 올린다.
    LaunchedEffect(isDiscardDialogVisible) {
        if (isDiscardDialogVisible) sheetState.show()
    }

    ModalBottomSheet(
        onDismissRequest = onRequestClose,
        sheetState = sheetState,
        shape = UntangleTheme.shapes.sheet,
        containerColor = colors.background.gray,
        contentColor = colors.label.strong,
        scrimColor = colors.scrim,
        dragHandle = null,
    ) {
        // ⚠️ 포커스·키보드 핸들은 **반드시 시트 콘텐츠 안에서** 읽는다. `ModalBottomSheet`은 자체
        // window라 바깥에서 읽은 핸들은 메인 window를 가리켜 IME를 내리지 못한다.
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        // 순서 주의: `hide()`는 현재 입력 세션에 위임하므로 포커스를 먼저 풀면 no-op이 된다.
        val dismissKeyboard: () -> Unit = {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
        var confirmDelete by rememberSaveable { mutableStateOf(false) }
        var dateSheetOpen by rememberSaveable { mutableStateOf(false) }
        val hasFloatingButtons = onDelete != null || onStartTimer != null

        // `ModalBottomSheet`은 키보드만큼 시트 창을 줄이고(그 안에서 키보드 인셋을 소비한다) 펼친 앵커를
        // `창 높이 - 시트 높이`로 잡는다. 시트 높이를 창 높이에서 위쪽 틈을 뺀 값으로 두어야 앵커가 그 틈에
        // 머문다 — 고정 높이면 키보드가 뜰 때 앵커가 0으로 눌려 시트가 맨 위로 밀린다. 틈은 열릴 때 잰
        // 최대 높이로 얼린다(`BoxWithConstraints`는 `SubcomposeLayout`이라 갱신은 effect로 미룬다).
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            var availableHeight by remember { mutableStateOf(maxHeight) }
            LaunchedEffect(maxHeight) { availableHeight = maxOf(availableHeight, maxHeight) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(maxHeight - availableHeight * (1 - SHEET_HEIGHT_RATIO)),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    EditSheetHeader(
                        onClose = { if (isDirty) onRequestClose() else slideOutThen(onRequestClose) },
                        onSave = { slideOutThen(onSave) },
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .nestedScroll(ScrollResidueGuard)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        // 빈 여백 탭 → 키보드 내림(메모는 Enter가 줄바꿈이라 이게 유일한 dismiss 경로).
                        // 스크롤 Column이 아니라 안쪽 래퍼에 다는 이유: 스크롤 드래그와 탭 감지가 같은
                        // 노드에서 경합하지 않게.
                        Column(
                            verticalArrangement = Arrangement.spacedBy(dimens.space3),
                            modifier = Modifier
                                .pointerInput(Unit) { detectTapGestures { dismissKeyboard() } }
                                .padding(
                                    start = dimens.space4,
                                    end = dimens.space4,
                                    top = dimens.space2,
                                    bottom = if (hasFloatingButtons) FloatingButtonClearance else 0.dp,
                                ),
                        ) {
                            TitleCard(
                                title = title,
                                isDone = isDone,
                                onToggleDone = onToggleDone,
                                onChange = onTitleChange,
                                onDone = dismissKeyboard,
                            )
                            AttributesCard(
                                schedule = schedule,
                                estimatedMinutes = estimatedMinutes,
                                onEstimateChange = onEstimateChange,
                                focusedSeconds = focusedSeconds,
                                onDateClick = {
                                    dismissKeyboard()
                                    dateSheetOpen = true
                                },
                                onBeforeOpen = dismissKeyboard,
                            )
                            SubtaskCard(
                                subtasks = subtasks,
                                onSplit = onSplit,
                                onAdd = onAddSubtask,
                                onRename = onRenameSubtask,
                                onToggle = onToggleSubtask,
                                onDelete = onDeleteSubtask,
                                onReorder = onReorderSubtasks,
                                onBeforeMenuOpen = dismissKeyboard,
                            )
                            MemoCard(memo = memo, onChange = onMemoChange)
                        }
                    }
                }

                // 키보드가 올라오면 숨긴다 — 시트 바닥에 고정된 버튼이라 IME가 콘텐츠를 밀어 올리면
                // 하위 행 위에 겹쳐 뜬다. 편집 중에 필요한 버튼도 아니다.
                if (!WindowInsets.isImeVisible) {
                    if (onDelete != null) {
                        UntangleDeleteButton(
                            onClick = {
                                dismissKeyboard()
                                confirmDelete = true
                            },
                            contentDescription = stringResource(R.string.ui_delete),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = UntangleTheme.dimens.space7, bottom = UntangleTheme.dimens.space5),
                        )
                    }
                    if (onStartTimer != null) {
                        StartTimerButton(
                            onClick = onStartTimer,
                            modifier = Modifier.align(Alignment.BottomEnd),
                        )
                    }
                }

                if (dateSheetOpen && schedule != null) {
                    DateSheet(
                        day = schedule.day,
                        startTime = schedule.startTime,
                        remindBeforeMinutes = schedule.remindBeforeMinutes,
                        today = schedule.today,
                        onConfirm = { day, time, remindBeforeMinutes ->
                            schedule.onChange(day, time, remindBeforeMinutes)
                            dateSheetOpen = false
                        },
                        onDismiss = { dateSheetOpen = false },
                        onClear = schedule.onClear?.let { clear ->
                            {
                                clear()
                                dateSheetOpen = false
                            }
                        },
                    )
                }

                // 스낵바는 시트 window에 가려지고 Dialog는 자체 window라 시트 위에 그려진다 —
                // 삭제·취소 확인이 실행취소 대신 다이얼로그를 쓰는 이유.
                if (confirmDelete && onDelete != null) {
                    UntangleDialog(
                        title = stringResource(R.string.ui_edit_sheet_delete_dialog_title),
                        text = stringResource(R.string.ui_edit_sheet_delete_dialog_body),
                        confirmLabel = stringResource(R.string.ui_delete),
                        dismissLabel = stringResource(R.string.ui_cancel),
                        destructive = true,
                        onConfirm = {
                            confirmDelete = false
                            slideOutThen(onDelete)
                        },
                        onDismissRequest = { confirmDelete = false },
                    )
                }
                // 두 버튼이 서로 다른 결과를 남기므로 바깥 탭으로는 닫지 않는다.
                if (isDiscardDialogVisible) {
                    UntangleDialog(
                        title = stringResource(R.string.ui_edit_sheet_save_prompt_title),
                        text = stringResource(R.string.ui_edit_sheet_save_prompt_body),
                        confirmLabel = stringResource(R.string.ui_edit_sheet_cd_save),
                        dismissLabel = stringResource(R.string.ui_edit_sheet_discard),
                        dismissOnOutside = false,
                        onConfirm = { slideOutThen(onSave) },
                        onDismissRequest = { slideOutThen(onDiscard) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EditSheetHeader(
    onClose: () -> Unit,
    onSave: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = CardPaddingH,
                end = CardPaddingH,
                top = UntangleTheme.dimens.space6,
                bottom = UntangleTheme.dimens.space4,
            ),
    ) {
        HeaderCircleButton(
            icon = UntangleIcons.X,
            contentDescription = stringResource(R.string.ui_cd_close),
            background = colors.background.basic,
            tint = colors.label.strong,
            onClick = onClose,
        )
        Text(
            text = stringResource(R.string.ui_edit_sheet_title),
            style = UntangleTheme.typography.title3,
            color = colors.label.strong,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        HeaderCircleButton(
            icon = UntangleIcons.Check,
            contentDescription = stringResource(R.string.ui_edit_sheet_cd_save),
            background = colors.primary.normal,
            tint = colors.staticWhite,
            onClick = onSave,
        )
    }
}

/** `UntangleIconButton`의 style 4종엔 흰 배경 원형이 없어 아톰 대신 원형 컨테이너를 조합한다. */
@Composable
private fun HeaderCircleButton(
    icon: ImageVector,
    contentDescription: String,
    background: Color,
    tint: Color,
    onClick: () -> Unit,
) {
    UntangleIconCircle(
        modifier = Modifier.pressScaleClickable(onClick = onClick),
        backgroundColor = background,
        contentColor = tint,
        size = CircleButtonSize,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(UntangleIconSize.medium),
        )
    }
}

@Composable
private fun TitleCard(
    title: String,
    isDone: Boolean,
    onToggleDone: (() -> Unit)?,
    onChange: (String) -> Unit,
    onDone: () -> Unit,
) {
    val colors = UntangleTheme.colors
    // 조합 범위는 필드를 소유한 이 카드가 든다 — 초안을 고치는 곳이 여기뿐이라 되받지 않는다.
    var field by remember { mutableStateOf(TextFieldValue(title)) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(colors.background.basic)
            .padding(CardPaddingH),
    ) {
        if (onToggleDone != null) {
            UntangleCheckbox(
                checked = isDone,
                onToggle = onToggleDone,
                size = UntangleCheckboxSize.medium,
            )
        }
        UntangleTextField(
            value = field,
            // 물리 키보드 Enter·여러 줄 붙여넣기는 IME Done 경로를 지나지 않아 여기서 개행을 접는다.
            // 접을 게 없으면 값을 그대로 흘린다 — 텍스트를 건드리면 조합이 끊긴다.
            onValueChange = { value ->
                val folded = value.text.replace("\n", " ")
                field = if (folded == value.text) value else value.copy(text = folded, selection = TextRange(folded.length))
                onChange(field.text)
            },
            textStyle = UntangleTheme.typography.title3.copy(color = colors.label.strong),
            backgroundColor = Color.Transparent,
            contentPadding = PaddingValues(0.dp),
            // singleLine은 false 유지 — imeAction이 Default가 아니면 wrap을 잃지 않고 Enter 키만 바뀐다.
            singleLine = false,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.weight(1f),
        )
    }
}

/** Figma M-2~M-5 `1745:43652`. */
@Composable
private fun AttributesCard(
    schedule: EditSheetSchedule?,
    estimatedMinutes: Int?,
    onEstimateChange: (Int?) -> Unit,
    focusedSeconds: Int,
    onDateClick: () -> Unit,
    onBeforeOpen: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(colors.background.basic),
    ) {
        if (schedule != null) {
            Column(modifier = Modifier.padding(vertical = dimens.space1)) {
                ScheduleRow(
                    label = stringResource(R.string.ui_date),
                    value = schedule.dayLabel,
                    labelColor = colors.label.strong,
                    spec = EditSheetRowSpec,
                    modifier = Modifier.pressScaleClickable(
                        onClick = onDateClick,
                        pressedScale = UntangleDimens.PRESS_SCALE_CARD,
                    ),
                ) {
                    ScheduleTrailingGlyph(icon = UntangleIcons.ArrowRight)
                }
                StartTimeRow(
                    startTime = schedule.startTime,
                    spec = EditSheetRowSpec,
                    onBeforeOpen = onBeforeOpen,
                    enabled = schedule.day != null,
                    onChange = schedule.onStartTimeChange,
                )
                ReminderRow(
                    startTime = schedule.startTime,
                    minutesBefore = schedule.remindBeforeMinutes,
                    actualTime = schedule.remindAt,
                    onChange = schedule.onReminderChange,
                    spec = EditSheetRowSpec,
                    onBeforeOpen = onBeforeOpen,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dimens.hairline)
                    .background(colors.line.light),
            )
        }

        val focused = focusLabel(focusedSeconds)
        AttributeRow(
            label = stringResource(R.string.ui_edit_sheet_estimate_label),
            bottomPadding = if (focused != null) dimens.space1 else dimens.space3,
        ) {
            Box {
                var wheelOpen by remember { mutableStateOf(false) }
                EstimatePill(
                    minutes = estimatedMinutes,
                    onClick = {
                        onBeforeOpen()
                        wheelOpen = !wheelOpen
                    },
                )
                if (wheelOpen) {
                    // 스크롤이 멎을 때마다 닫으면 값을 고르는 도중에 사라진다 — 확정은 값 반영뿐이고,
                    // 닫는 것은 바깥 탭이나 뒤로가기다.
                    DurationWheelPopup(
                        minutes = estimatedMinutes,
                        maxHours = ESTIMATE_MAX_HOURS,
                        minMinutes = ESTIMATE_MIN_MINUTES,
                        onSelect = onEstimateChange,
                        onDismissRequest = { wheelOpen = false },
                    )
                }
            }
        }

        // 누적이 없으면 행을 그리지 않는다 — 값 없는 행은 읽는 사람에게 아무것도 알려주지 않는다.
        focused?.let {
            AttributeRow(label = stringResource(R.string.ui_edit_sheet_focused_label), topPadding = 0.dp) {
                FocusedTimePill(text = focused)
            }
        }
    }
}

@Composable
private fun AttributeRow(
    label: String,
    topPadding: Dp = UntangleTheme.dimens.space3,
    bottomPadding: Dp = UntangleTheme.dimens.space3,
    trailing: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = CardPaddingH,
                end = UntangleTheme.dimens.space4,
                top = topPadding,
                bottom = bottomPadding,
            ),
    ) {
        Text(
            text = label,
            style = UntangleTheme.typography.body1,
            color = UntangleTheme.colors.label.strong,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

/** 값이 없으면 시계 글리프만 남는다 — "미설정" 문구를 두지 않는다. */
@Composable
private fun EstimatePill(
    minutes: Int?,
    onClick: () -> Unit,
) {
    AttributePill(
        icon = UntangleIcons.Time,
        label = minutes?.let { estimateLabel(it) },
        onClick = onClick,
    )
}

@Composable
private fun FocusedTimePill(text: String) {
    Text(
        text = text,
        style = UntangleTheme.typography.body3,
        color = UntangleTheme.colors.primary.strong,
        modifier = Modifier
            .clip(UntangleTheme.shapes.pill)
            .background(UntangleTheme.colors.background.lightViolet)
            .padding(
                horizontal = UntangleTheme.dimens.space3,
                vertical = UntangleTheme.dimens.space2,
            ),
    )
}

@Composable
private fun AttributePill(
    icon: ImageVector,
    label: String?,
    onClick: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.space1),
        modifier = Modifier
            .pressScaleClickable(onClick = onClick)
            .clip(UntangleTheme.shapes.pill)
            .background(colors.background.darkgray)
            .padding(horizontal = dimens.space3, vertical = dimens.space2),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.label.neutral,
            modifier = Modifier.size(UntangleIconSize.medium),
        )
        if (label != null) {
            Text(
                text = label,
                style = UntangleTheme.typography.body3,
                color = colors.label.normal,
            )
        }
    }
}

@Composable
private fun SubtaskCard(
    subtasks: List<EditSheetSubtask>,
    onSplit: (() -> Unit)?,
    onAdd: (String) -> Unit,
    onRename: (id: String, title: String) -> Unit,
    onToggle: (id: String) -> Unit,
    onDelete: (id: String) -> Unit,
    onReorder: (ids: List<String>) -> Unit,
    onBeforeMenuOpen: () -> Unit,
) {
    val colors = UntangleTheme.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(colors.background.basic)
            .padding(vertical = UntangleTheme.dimens.space1),
    ) {
        SubtaskHeaderRow(
            doneCount = subtasks.count { it.isDone },
            totalCount = subtasks.size,
            onSplit = onSplit,
        )
        AddSubtaskRow(onSubmit = onAdd)

        ReorderableColumn(
            list = subtasks,
            // 완료 행은 호출자가 완료 시각으로 다시 늘어놓으므로 끌지 않고, 미완료 행도 그 아래로 놓지 않는다.
            onSettle = { from, to ->
                val target = to.coerceAtMost(subtasks.indexOfLast { !it.isDone })
                onReorder(subtasks.map(EditSheetSubtask::id).toMutableList().apply { add(target, removeAt(from)) })
            },
        ) { _, subtask, isDragging ->
            // key(id) 필수: 완료된 행이 목록을 떠나면 다음 행이 슬롯을 물려받는데, identity가
            // 없으면 체크박스 애니메이션 상태까지 상속해 한 프레임 체크된 채 번쩍인다.
            key(subtask.id) {
                ReorderableItem {
                    SubtaskRow(
                        subtask = subtask,
                        isDragging = isDragging,
                        onRename = { onRename(subtask.id, it) },
                        onToggle = { onToggle(subtask.id) },
                        onDelete = { onDelete(subtask.id) },
                        onBeforeMenuOpen = onBeforeMenuOpen,
                        modifier = Modifier.longPressDraggableHandle(
                            enabled = !subtask.isDone,
                            onDragStarted = { onBeforeMenuOpen() },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun SubtaskHeaderRow(
    doneCount: Int,
    totalCount: Int,
    onSplit: (() -> Unit)?,
) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CardPaddingH, vertical = UntangleTheme.dimens.space2),
    ) {
        Text(
            text = stringResource(R.string.ui_edit_sheet_subtask_section),
            style = UntangleTheme.typography.subtitle1,
            color = colors.label.strong,
        )
        if (onSplit != null) {
            SplitButton(hasSubtasks = totalCount > 0, onClick = onSplit)
        }
        Spacer(Modifier.weight(1f))
        if (totalCount > 0) {
            Text(
                text = "$doneCount / $totalCount",
                style = UntangleTheme.typography.caption2,
                color = colors.label.alternative,
            )
        }
    }
}

/** Figma `Btn/Split` `778:581`. */
@Composable
private fun SplitButton(
    hasSubtasks: Boolean,
    onClick: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = Modifier
            .pressScaleClickable(onClick = onClick)
            .clip(UntangleTheme.shapes.md)
            .background(colors.primary.lighter)
            .padding(horizontal = UntangleTheme.dimens.space2, vertical = UntangleTheme.dimens.space1),
    ) {
        Icon(
            imageVector = UntangleIcons.Scissors,
            contentDescription = null,
            tint = colors.primary.strong,
            modifier = Modifier.size(UntangleIconSize.small),
        )
        Text(
            text = if (hasSubtasks) {
                stringResource(R.string.ui_edit_sheet_split_more_cta)
            } else {
                stringResource(R.string.ui_edit_sheet_split_cta)
            },
            style = UntangleTheme.typography.caption1.copy(fontWeight = FontWeight.SemiBold),
            color = colors.primary.strong,
        )
    }
}

/** IME Done은 insert 후 필드를 비우되 **포커스는 유지**한다(연속 입력). */
@Composable
private fun AddSubtaskRow(onSubmit: (String) -> Unit) {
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CardPaddingH, vertical = UntangleTheme.dimens.space2),
    ) {
        Icon(
            imageVector = UntangleIcons.Plus,
            contentDescription = null,
            tint = colors.label.assistive,
            modifier = Modifier.size(UntangleIconSize.medium),
        )
        BasicTextField(
            value = draft,
            onValueChange = { draft = it },
            singleLine = true,
            textStyle = typography.body4.copy(color = colors.label.normal),
            cursorBrush = SolidColor(colors.primary.normal),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (draft.isEmpty()) {
                    Text(
                        text = stringResource(R.string.ui_edit_sheet_subtask_add_placeholder),
                        color = colors.label.assistive,
                        style = typography.body4,
                    )
                }
                inner()
            },
        )
    }
}

@Composable
private fun SubtaskRow(
    subtask: EditSheetSubtask,
    isDragging: Boolean,
    onRename: (String) -> Unit,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onBeforeMenuOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    val focusManager = LocalFocusManager.current

    // `null` = 읽기 모드. String이 아니라 [TextFieldValue]를 드는 이유: String 필드는 포커스를
    // 받을 때 selection이 0이라 커서가 텍스트 맨 앞에 붙는다.
    var editing by remember { mutableStateOf<TextFieldValue?>(null) }
    var hadFocus by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    fun startEditing() {
        editing = TextFieldValue(subtask.title, selection = TextRange(subtask.title.length))
    }

    // 타이핑마다 초안에 실어 보낸다 — 포커스가 살아 있는 채로 저장(✓)을 눌러도 편집이 유실되지 않는다.
    fun onEdit(value: TextFieldValue) {
        editing = value
        val trimmed = value.text.trim()
        if (trimmed.isNotEmpty() && trimmed != subtask.title) onRename(trimmed)
    }

    val isEditing = editing != null
    LaunchedEffect(isEditing) {
        if (isEditing) focusRequester.requestFocus()
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        modifier = modifier
            .fillMaxWidth()
            // 끄는 행은 다른 행 위를 지나므로 바닥을 칠해 아래 글이 비치지 않게 한다.
            .shadow(if (isDragging) UntangleTheme.dimens.cardElevation else 0.dp)
            .background(colors.background.basic)
            .padding(horizontal = CardPaddingH, vertical = UntangleTheme.dimens.space2),
    ) {
        UntangleCheckbox(
            checked = subtask.isDone,
            onToggle = onToggle,
            size = SubtaskCheckSize,
            shape = UntangleCheckboxShape.Box,
        )

        val value = editing
        if (value != null) {
            BasicTextField(
                value = value,
                onValueChange = ::onEdit,
                singleLine = true,
                textStyle = typography.body3.copy(color = colors.label.normal),
                cursorBrush = SolidColor(colors.primary.normal),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onFocusChanged { state ->
                        // 포커스를 잃으면 읽기 모드로 돌아간다 — 값은 이미 초안에 있다.
                        if (state.isFocused) hadFocus = true else if (hadFocus) editing = null
                    },
            )
        } else {
            Text(
                text = subtask.title,
                style = typography.body3,
                color = if (subtask.isDone) colors.label.alternative else colors.label.normal,
                modifier = Modifier
                    .weight(1f)
                    .pressScaleClickable(onClick = { startEditing() }),
            )
        }

        if (subtask.isDone) {
            focusLabel(subtask.focusedSeconds)?.let { UntangleBadge(text = it) }
        }

        SubtaskRowMenu(
            canDelete = subtask.canDelete,
            onEdit = { startEditing() },
            onDelete = onDelete,
            onBeforeOpen = onBeforeMenuOpen,
        )
    }
}

/**
 * 디자인에는 없지만 남긴다 — 이 행의 삭제 경로가 여기뿐이고 대체 어포던스(스와이프 등)를 두지
 * 않았다. 제목 탭 인라인 편집이 안 보이는 사용자에게 "수정"도 같은 이유로 남는다.
 */
@Composable
private fun SubtaskRowMenu(
    canDelete: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onBeforeOpen: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    Box {
        var menuOpen by remember { mutableStateOf(false) }
        UntangleIconButton(
            icon = UntangleIcons.MeatballHorizontal,
            onClick = {
                onBeforeOpen()
                menuOpen = true
            },
            contentDescription = stringResource(R.string.ui_edit_sheet_subtask_cd_options),
            style = UntangleIconButtonStyle.Plain,
            size = UntangleTheme.dimens.space7,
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
                        text = stringResource(R.string.ui_edit_sheet_subtask_edit),
                        style = typography.body1,
                        color = colors.label.strong,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = UntangleIcons.Pen,
                        contentDescription = null,
                        tint = colors.label.neutral,
                        modifier = Modifier.size(UntangleIconSize.medium),
                    )
                },
                onClick = {
                    menuOpen = false
                    onEdit()
                },
            )
            if (canDelete) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.ui_delete),
                            style = typography.body1,
                            color = colors.priorityHigh.strong,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = UntangleIcons.Trash,
                            contentDescription = null,
                            tint = colors.priorityHigh.strong,
                            modifier = Modifier.size(UntangleIconSize.medium),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun MemoCard(
    memo: String,
    onChange: (String) -> Unit,
) {
    val colors = UntangleTheme.colors
    var field by remember { mutableStateOf(TextFieldValue(memo)) }
    Column(
        verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(colors.background.basic)
            .padding(
                start = CardPaddingH,
                end = CardPaddingH,
                top = UntangleTheme.dimens.space4,
                bottom = UntangleTheme.dimens.space16,
            ),
    ) {
        Text(
            text = stringResource(R.string.ui_memo_label),
            style = UntangleTheme.typography.caption1,
            color = colors.label.alternative,
        )
        UntangleTextField(
            value = field,
            onValueChange = {
                field = it
                onChange(it.text)
            },
            placeholder = stringResource(R.string.ui_edit_sheet_memo_placeholder),
            textStyle = UntangleTheme.typography.body4.copy(color = colors.label.normal),
            backgroundColor = Color.Transparent,
            contentPadding = PaddingValues(0.dp),
            singleLine = false,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 흰 원 바탕에 빨간 휴지통 글리프를 얹은 삭제 버튼이다. 수정 시트와 채팅 녹음 바가 같은 모양을 쓴다. */
@Composable
fun UntangleDeleteButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .pressScaleClickable(onClick = onClick)
            .size(CircleButtonSize)
            .shadow(dimens.cardElevation, CircleShape)
            .background(colors.background.basic, CircleShape)
            .border(dimens.hairline, colors.label.disable, CircleShape),
    ) {
        Icon(
            imageVector = UntangleIcons.Trash,
            contentDescription = contentDescription,
            tint = colors.priorityHigh.strong,
            modifier = Modifier.size(UntangleIconSize.medium),
        )
    }
}

/** 스크롤과 무관하게 우하단에 뜬다 — 삭제 버튼과 같은 높이·같은 시트 Box의 형제다. */
@Composable
private fun StartTimerButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val shape = UntangleTheme.shapes.pill
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .padding(end = dimens.space7, bottom = dimens.space5)
            .pressScaleClickable(onClick = onClick)
            .height(StartTimerButtonHeight)
            .shadow(dimens.cardElevation, shape)
            .background(colors.background.basic, shape)
            .border(dimens.hairline, colors.label.disable, shape)
            .padding(horizontal = dimens.space5),
    ) {
        Text(
            text = stringResource(R.string.ui_edit_sheet_start_timer),
            style = UntangleTheme.typography.button2,
            color = colors.label.strong,
        )
    }
}
