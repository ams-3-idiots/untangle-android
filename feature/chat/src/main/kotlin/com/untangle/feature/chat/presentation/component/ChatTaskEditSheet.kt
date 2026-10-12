package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxShape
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
import com.untangle.core.ui.component.DateSheet
import com.untangle.core.ui.component.DurationWheelPopup
import com.untangle.core.ui.component.EditSheetRowSpec
import com.untangle.core.ui.component.ReminderRow
import com.untangle.core.ui.component.ScheduleRow
import com.untangle.core.ui.component.ScheduleTrailingGlyph
import com.untangle.core.ui.component.StartTimeRow
import com.untangle.core.ui.component.estimateLabel
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import com.untangle.feature.chat.presentation.util.ChatEditDraft
import com.untangle.feature.chat.presentation.util.applyTo
import com.untangle.feature.chat.presentation.util.plannedDateLabel
import com.untangle.feature.chat.presentation.util.reminderInterval
import com.untangle.feature.chat.presentation.util.toEditDraft
import com.untangle.feature.chat.presentation.util.unpinDefaultDay
import com.untangle.feature.chat.presentation.util.withReminderBefore
import com.untangle.feature.chat.presentation.util.withSchedule
import com.untangle.feature.chat.presentation.util.withStartTime
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.launch

/** 정본 799:14410 기준 시트 높이 / 화면 높이. */
private const val SHEET_HEIGHT_RATIO = 0.95f

private val CircleButtonSize = 44.dp

private val SubtaskCheckSize = 22.dp

private const val ESTIMATE_MAX_HOURS = 12

/** 스크롤 영역이 쓰지 못한 잔여 delta·fling을 삼켜 시트가 오르내리지 않게 한다. 스와이프로 닫는 경로는 헤더 드래그에 남는다. */
private val ScrollResidueGuard = object : NestedScrollConnection {

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = available

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

/**
 * 「할 일 수정」 시트(Figma `798:14393`) — 쪼개기 결과 카드의 **저장 전 초안**을 고친다. Room·서버에
 * 닿지 않으므로 값은 전부 로컬이고 ✓(확정)만이 [onConfirm]으로 되돌려 준다.
 *
 * 셸이 `UntangleBottomSheet`이 아닌 이유: 회색 바닥 + 드래그 핸들 없는 84dp 헤더라 그 아톰의
 * 스펙(흰 바닥·핸들)과 겹치는 부분이 없다. 셸(높이 동결·폐기 확인)과 하위 작업 행 메뉴는
 * `feature:plan`의 `EditTaskSheet` 사본이라 한쪽을 고치면 다른 쪽도 맞춘다(`feature ↛ feature`).
 *
 * @param sentDay 이 턴에 보낸 부모의 날짜. 응답은 기존 부모의 날짜를 돌려주지 않으므로(null = 그대로) 날짜 없는
 * 카드는 이 날을, 없으면 논리적 오늘을 기본 날로 쓴다 — 다른 날 일정에 시각만 정해도 오늘로 옮겨지지 않게.
 * @param canDeleteExistingSubtasks 카드의 하위 작업 삭제 메뉴를 여는지 — 새 부모 카드이거나 기준선이 실린
 * 카드면 연다(기준선 단계는 저장이 지우고, AI가 새로 제안한 단계는 저장하지 않으면 그만이다). 기준선 키가
 * 없던 옛 카드는 저장이 지우지 못해 숨긴다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatTaskEditSheet(
    parent: TaskUiState,
    subtasks: List<SubtaskUiState>,
    sentDay: LocalDate?,
    canDeleteExistingSubtasks: Boolean,
    onConfirm: (TaskUiState, List<SubtaskUiState>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    val origin = remember(parent.id) { parent.toEditDraft(subtasks) }
    var draft by remember(parent.id) { mutableStateOf(origin) }
    val today = remember { logicalToday() }
    val defaultDay = sentDay ?: today
    val settled = draft.unpinDefaultDay(origin, defaultDay)
    val isDirty = settled != origin
    var discardVisible by remember { mutableStateOf(false) }
    var dateSheetOpen by remember { mutableStateOf(false) }
    val undeletableIds = remember(origin, canDeleteExistingSubtasks) {
        if (canDeleteExistingSubtasks) emptySet<String>() else origin.subtasks.map { it.id }.toSet()
    }

    // 인텐트를 먼저 보내면 카드가 갱신되며 컴포저블이 걷어져 시트가 애니메이션 없이 없어진다 —
    // 내려가는 애니메이션이 끝난 뒤에 알린다.
    fun slideOutThen(notify: () -> Unit) {
        scope.launch {
            sheetState.hide()
            notify()
        }
    }

    fun confirm() {
        // 손대지 않은 ✓가 서버 제목의 앞뒤 공백을 trim해 하지 않은 수정으로 기록되지 않게 한다.
        if (!isDirty) return slideOutThen(onDismiss)
        val confirmed = settled.copy(title = settled.title.trim().ifEmpty { origin.title })
        slideOutThen { onConfirm(confirmed.applyTo(parent), confirmed.subtasks) }
    }

    // 스와이프 dismiss는 시트를 끝까지 내린 뒤에야 onDismissRequest를 부른다 — 되돌릴 값이 있어
    // 닫히지 않고 확인만 뜨는 경로에서 시트를 다시 올린다.
    LaunchedEffect(discardVisible) {
        if (discardVisible) sheetState.show()
    }

    ModalBottomSheet(
        onDismissRequest = { if (isDirty) discardVisible = true else onDismiss() },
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

        // 높이는 열릴 때 잰 가용 높이로 얼린다 — 비율 높이는 키보드 애니메이션 매 프레임 재측정돼 시트
        // 드래그 앵커가 제스처 도중 재산정된다. 얼린 값은 줄지 않게 최대값으로 수렴시키되, 갱신은
        // effect로 미룬다(`BoxWithConstraints`는 측정 중 상태를 쓸 수 없다). 가용 높이를 다 쓰지 않고
        // 비율로 묶어야 스크림 띠와 상단 라운드가 남는다.
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            var availableHeight by remember { mutableStateOf(maxHeight) }
            LaunchedEffect(maxHeight) { availableHeight = maxOf(availableHeight, maxHeight) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(availableHeight * SHEET_HEIGHT_RATIO)
                    .imePadding(),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    EditSheetHeader(
                        onClose = { if (isDirty) discardVisible = true else slideOutThen(onDismiss) },
                        onConfirm = ::confirm,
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
                                .padding(start = dimens.space4, end = dimens.space4, top = dimens.space2),
                        ) {
                            TitleCard(
                                title = draft.title,
                                onChange = { draft = draft.copy(title = it) },
                                onDone = dismissKeyboard,
                            )
                            AttributesCard(
                                draft = draft,
                                defaultDay = defaultDay,
                                today = today,
                                onStartTimeChange = { draft = draft.withStartTime(it, defaultDay) },
                                onReminderChange = { draft = draft.withReminderBefore(it) },
                                onMinutesChange = { draft = draft.copy(minutes = it) },
                                onDateClick = {
                                    dismissKeyboard()
                                    dateSheetOpen = true
                                },
                                onBeforeOpen = dismissKeyboard,
                            )
                            SubtaskCard(
                                steps = draft.subtasks,
                                undeletableIds = undeletableIds,
                                onChange = { draft = draft.copy(subtasks = it) },
                                onBeforeMenuOpen = dismissKeyboard,
                            )
                            MemoCard(memo = draft.memo, onChange = { draft = draft.copy(memo = it) })
                        }
                    }
                }

                if (dateSheetOpen) {
                    DateSheet(
                        day = draft.plannedFor ?: defaultDay,
                        startTime = draft.startTime,
                        remindBeforeMinutes = draft.reminderInterval(),
                        today = today,
                        onConfirm = { day, time, remindBeforeMinutes ->
                            draft = draft.withSchedule(day, time, remindBeforeMinutes)
                            dateSheetOpen = false
                        },
                        onDismiss = { dateSheetOpen = false },
                    )
                }

                // 두 버튼이 서로 다른 결과를 남기므로 바깥 탭으로는 닫지 않는다.
                if (discardVisible) {
                    UntangleDialog(
                        title = stringResource(R.string.chat_edit_save_prompt_title),
                        text = stringResource(R.string.chat_edit_save_prompt_body),
                        confirmLabel = stringResource(R.string.chat_edit_cd_confirm),
                        dismissLabel = stringResource(R.string.chat_edit_discard),
                        dismissOnOutside = false,
                        onConfirm = ::confirm,
                        onDismissRequest = { slideOutThen(onDismiss) },
                    )
                }
            }
        }
    }
}

/* ===== 헤더 ===== */

@Composable
private fun EditSheetHeader(
    onClose: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = UntangleTheme.dimens.space5,
                end = UntangleTheme.dimens.space5,
                top = UntangleTheme.dimens.space6,
                bottom = UntangleTheme.dimens.space4,
            ),
    ) {
        HeaderCircleButton(
            icon = UntangleIcons.X,
            contentDescription = stringResource(R.string.chat_edit_cd_close),
            background = colors.background.basic,
            tint = colors.label.strong,
            onClick = onClose,
        )
        Text(
            text = stringResource(R.string.chat_edit_sheet_title),
            style = UntangleTheme.typography.title3,
            color = colors.label.strong,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        HeaderCircleButton(
            icon = UntangleIcons.Check,
            contentDescription = stringResource(R.string.chat_edit_cd_confirm),
            background = colors.primary.normal,
            tint = colors.staticWhite,
            onClick = onConfirm,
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

/* ===== 카드 ===== */

@Composable
private fun TitleCard(
    title: String,
    onChange: (String) -> Unit,
    onDone: () -> Unit,
) {
    val colors = UntangleTheme.colors
    // 조합 범위는 필드를 소유한 이 카드가 든다 — 초안을 고치는 곳이 여기뿐이라 되받지 않는다.
    var field by remember { mutableStateOf(TextFieldValue(title)) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(colors.background.basic)
            .padding(UntangleTheme.dimens.space5),
    ) {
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
    draft: ChatEditDraft,
    defaultDay: LocalDate,
    today: LocalDate,
    onStartTimeChange: (LocalTime?) -> Unit,
    onReminderChange: (Int?) -> Unit,
    onMinutesChange: (Int?) -> Unit,
    onDateClick: () -> Unit,
    onBeforeOpen: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(colors.background.basic),
    ) {
        Column(modifier = Modifier.padding(vertical = UntangleTheme.dimens.space1)) {
            // 날짜가 없는 부모도 줄에는 기본 날을 보인다 — 초안의 날짜는 사용자가 정하기 전까지 null이다.
            ScheduleRow(
                label = stringResource(R.string.chat_edit_date_label),
                value = context.plannedDateLabel(draft.plannedFor ?: defaultDay, today),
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
                startTime = draft.startTime,
                spec = EditSheetRowSpec,
                onBeforeOpen = onBeforeOpen,
                onChange = onStartTimeChange,
            )
            ReminderRow(
                startTime = draft.startTime,
                minutesBefore = draft.reminderInterval(),
                actualTime = draft.remindAt?.toWallClockTime(),
                onChange = onReminderChange,
                spec = EditSheetRowSpec,
                onBeforeOpen = onBeforeOpen,
            )
        }

        FieldDivider()

        AttributeRow(label = stringResource(R.string.chat_edit_estimate_label)) {
            Box {
                var wheelOpen by remember { mutableStateOf(false) }
                AttributePill(
                    icon = UntangleIcons.Time,
                    label = draft.minutes?.let { estimateLabel(it) },
                    onClick = {
                        onBeforeOpen()
                        wheelOpen = !wheelOpen
                    },
                )
                if (wheelOpen) {
                    // 스크롤이 멎을 때마다 닫으면 값을 고르는 도중에 사라진다 — 확정은 값 반영뿐이고,
                    // 닫는 것은 바깥 탭이나 뒤로가기다.
                    DurationWheelPopup(
                        minutes = draft.minutes,
                        maxHours = ESTIMATE_MAX_HOURS,
                        zeroAsNull = true,
                        onSelect = onMinutesChange,
                        onDismissRequest = { wheelOpen = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun AttributeRow(
    label: String,
    trailing: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = UntangleTheme.dimens.space5,
                end = UntangleTheme.dimens.space4,
                top = UntangleTheme.dimens.space3,
                bottom = UntangleTheme.dimens.space3,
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

/** 값이 없으면 글리프만 남는다 — "미설정" 문구는 이 모듈에 없고 새 키를 만들지 않는다. */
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

/** 행 순서는 화면 파티션일 뿐 — 카드가 실어 나르는 배열 순서(=실행 순서)를 재정렬하지 않는다. */
@Composable
private fun SubtaskCard(
    steps: List<SubtaskUiState>,
    undeletableIds: Set<String>,
    onChange: (List<SubtaskUiState>) -> Unit,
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
        SubtaskHeaderRow(doneCount = steps.count { it.isDone }, totalCount = steps.size)
        AddSubtaskRow(
            onSubmit = { title ->
                onChange(steps + SubtaskUiState(id = UUID.randomUUID().toString(), title = title))
            },
        )

        // key(id) 필수: 행이 목록을 떠나면 다음 행이 슬롯을 물려받는데, identity가 없으면 체크박스
        // 애니메이션 상태까지 상속해 한 프레임 체크된 채 번쩍인다.
        steps.forEach { step ->
            key(step.id) {
                SubtaskDraftRow(
                    step = step,
                    onToggle = {
                        onChange(steps.map { if (it.id == step.id) it.copy(isDone = !it.isDone) else it })
                    },
                    onRename = { title ->
                        onChange(steps.map { if (it.id == step.id) it.copy(title = title) else it })
                    },
                    canDelete = step.id !in undeletableIds,
                    onDelete = { onChange(steps.filterNot { it.id == step.id }) },
                    onBeforeMenuOpen = onBeforeMenuOpen,
                )
            }
        }
    }
}

@Composable
private fun SubtaskHeaderRow(
    doneCount: Int,
    totalCount: Int,
) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.space5, vertical = UntangleTheme.dimens.space2),
    ) {
        Text(
            text = stringResource(R.string.chat_edit_subtask_section),
            style = UntangleTheme.typography.subtitle1,
            color = colors.label.strong,
        )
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
            .padding(horizontal = UntangleTheme.dimens.space5, vertical = UntangleTheme.dimens.space2),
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
                        text = stringResource(R.string.chat_edit_subtask_add_placeholder),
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
private fun SubtaskDraftRow(
    step: SubtaskUiState,
    onToggle: () -> Unit,
    onRename: (String) -> Unit,
    canDelete: Boolean,
    onDelete: () -> Unit,
    onBeforeMenuOpen: () -> Unit,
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
        editing = TextFieldValue(step.title, TextRange(step.title.length))
    }

    val isEditing = editing != null
    LaunchedEffect(isEditing) {
        if (isEditing) focusRequester.requestFocus()
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.space5, vertical = UntangleTheme.dimens.space2),
    ) {
        UntangleCheckbox(
            checked = step.isDone,
            onToggle = onToggle,
            size = SubtaskCheckSize,
            shape = UntangleCheckboxShape.Box,
        )

        val value = editing
        if (value != null) {
            BasicTextField(
                value = value,
                // 빈 값은 흘리지 않는다 — 이 자리는 오타를 고치는 곳이고, 이름 없는 단계는 나중에
                // 홈에서 식별할 수 없다.
                onValueChange = { next ->
                    editing = next
                    val trimmed = next.text.trim()
                    if (trimmed.isNotEmpty() && trimmed != step.title) onRename(trimmed)
                },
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
                text = step.title,
                style = typography.body3,
                color = if (step.isDone) colors.label.alternative else colors.label.normal,
                modifier = Modifier
                    .weight(1f)
                    .pressScaleClickable(onClick = { startEditing() }),
            )
        }

        SubtaskRowMenu(
            canDelete = canDelete,
            onEdit = { startEditing() },
            onDelete = onDelete,
            onBeforeOpen = onBeforeMenuOpen,
        )
    }
}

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
            contentDescription = stringResource(R.string.chat_edit_subtask_cd_options),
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
                        text = stringResource(R.string.chat_action_edit),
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
                            text = stringResource(R.string.chat_edit_delete),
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
                start = UntangleTheme.dimens.space5,
                end = UntangleTheme.dimens.space5,
                top = UntangleTheme.dimens.space4,
                bottom = UntangleTheme.dimens.space16,
            ),
    ) {
        Text(
            text = stringResource(R.string.chat_edit_memo_label),
            style = UntangleTheme.typography.caption1,
            color = colors.label.alternative,
        )
        UntangleTextField(
            value = field,
            onValueChange = {
                field = it
                onChange(it.text)
            },
            placeholder = stringResource(R.string.chat_edit_memo_placeholder),
            textStyle = UntangleTheme.typography.body4.copy(color = colors.label.normal),
            backgroundColor = Color.Transparent,
            contentPadding = PaddingValues(0.dp),
            singleLine = false,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun FieldDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(UntangleTheme.dimens.hairline)
            .background(UntangleTheme.colors.line.light),
    )
}
