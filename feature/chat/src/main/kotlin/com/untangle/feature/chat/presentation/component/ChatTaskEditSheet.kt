package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import com.untangle.core.common.time.DAY_START_HOUR
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxShape
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.UntangleToggle
import com.untangle.core.designsystem.component.UntangleWheelItemHeight
import com.untangle.core.designsystem.component.UntangleWheelPicker
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.estimateLabel
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.launch

private val CardMargin = 16.dp

/** 정본 799:14410 기준 시트 높이 / 화면 높이. */
private const val SHEET_HEIGHT_RATIO = 0.95f

private val CardPaddingH = 20.dp

private val CircleButtonSize = 44.dp

private val SubtaskCheckSize = 22.dp

private val GlyphSize = 20.dp

/** 정본 799:14424 — 시각 줄은 알림 줄 라벨보다 안으로 들어간다. */
private val ReminderTimeIndent = 40.dp

/** 정본 799:14456 — 메모 필드 아래 여백(스크롤 끝에서 마지막 줄이 바닥에 붙지 않게). */
private val MemoBottomSpace = 60.dp

/**
 * 「할 일 수정」 시트(Figma `798:14393`) — 쪼개기 결과 카드의 **저장 전 초안**을 고친다. Room·서버에
 * 닿지 않으므로 값은 전부 로컬이고 ✓(확정)만이 [onConfirm]으로 되돌려 준다.
 *
 * 셸이 `UntangleBottomSheet`이 아닌 이유: 회색 바닥 + 드래그 핸들 없는 84dp 헤더라 그 아톰의
 * 스펙(흰 바닥·핸들)과 겹치는 부분이 없다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatTaskEditSheet(
    parent: TaskUiState,
    subtasks: List<SubtaskUiState>,
    onConfirm: (TaskUiState, List<SubtaskUiState>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    var title by remember(parent.id) { mutableStateOf(TextFieldValue(parent.title)) }
    var memo by remember(parent.id) { mutableStateOf(TextFieldValue(parent.description)) }
    var minutes by remember(parent.id) { mutableStateOf(parent.estimatedMinutes) }
    var remindAt by remember(parent.id) { mutableStateOf(parent.remindAt.toReminderTime()) }
    var steps by remember(parent.id) { mutableStateOf(subtasks) }

    // 인텐트를 먼저 보내면 카드가 갱신되며 컴포저블이 걷어져 시트가 애니메이션 없이 없어진다 —
    // 내려가는 애니메이션이 끝난 뒤에 알린다.
    fun slideOutThen(notify: () -> Unit) {
        scope.launch {
            sheetState.hide()
            notify()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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

        // 높이를 화면 비율로 묶는다 — `fillMaxSize()`면 시트가 가용 최대 높이까지 확장돼
        // 상태바 밑까지 꽉 차고, 스크림 띠도 상단 라운드도 보이지 않는다.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(SHEET_HEIGHT_RATIO)
                .imePadding(),
        ) {
            EditSheetHeader(
                onClose = { slideOutThen(onDismiss) },
                onConfirm = {
                    slideOutThen {
                        onConfirm(
                            parent.copy(
                                title = title.text.trim(),
                                description = memo.text,
                                estimatedMinutes = minutes,
                                remindAt = remindAt.toRemindStamp(),
                            ),
                            steps,
                        )
                    }
                },
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                // 빈 여백 탭 → 키보드 내림(메모는 Enter가 줄바꿈이라 이게 유일한 dismiss 경로).
                // 스크롤 Column이 아니라 안쪽 래퍼에 다는 이유: 스크롤 드래그와 탭 감지가 같은
                // 노드에서 경합하지 않게.
                Column(
                    verticalArrangement = Arrangement.spacedBy(dimens.space3),
                    modifier = Modifier
                        .pointerInput(Unit) { detectTapGestures { dismissKeyboard() } }
                        .padding(start = CardMargin, end = CardMargin, top = dimens.space2),
                ) {
                    TitleCard(title = title, onChange = { title = it }, onDone = dismissKeyboard)
                    AttributesCard(
                        minutes = minutes,
                        remindAt = remindAt,
                        onMinutesChange = { minutes = it },
                        onReminderChange = { remindAt = it },
                        onBeforeOpen = dismissKeyboard,
                    )
                    SubtaskCard(
                        steps = steps,
                        onChange = { steps = it },
                        onDone = dismissKeyboard,
                    )
                    MemoCard(memo = memo, onChange = { memo = it })
                }
            }
        }
    }
}

/* ===== 시각 변환 — 카드는 서버 ISO 문자열을, 시트는 벽시계 시각을 든다 ===== */

/**
 * 카드가 실어 온 서버 시각을 시트가 그리는 값으로. **파싱 실패는 알림 꺼짐**이다 — 서버 값이 어떤
 * 모양이든 화면이 깨지지 않아야 하고, 못 읽은 시각을 지어내 보여 주는 것보다 끄는 쪽이 정직하다.
 */
private fun String?.toReminderTime(): LocalTime? = this
    ?.let { runCatching { Instant.parse(it) }.getOrNull() }
    ?.atZone(ZoneId.systemDefault())
    ?.toLocalTime()

/**
 * 벽시계 시각에 날짜를 붙여 카드가 실어 나르는 표현으로 되돌린다. 챗이 만드는 행은 논리적 오늘에
 * 배정되고 논리적 하루가 04시에 끊기므로, 그 앞 시각은 달력상 다음 날이다.
 */
private fun LocalTime?.toRemindStamp(): String? {
    if (this == null) return null
    val logicalDay = logicalToday()
    val date = if (hour < DAY_START_HOUR) logicalDay.plusDays(1) else logicalDay
    return date.atTime(this).atZone(ZoneId.systemDefault()).toInstant().toUtcIsoMillis()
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
                start = CardPaddingH,
                end = CardPaddingH,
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
            modifier = Modifier.size(GlyphSize),
        )
    }
}

/* ===== 카드 ===== */

@Composable
private fun TitleCard(
    title: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    onDone: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(colors.background.basic)
            .padding(CardPaddingH),
    ) {
        UntangleTextField(
            value = title,
            // 물리 키보드 Enter·여러 줄 붙여넣기는 IME Done 경로를 지나지 않아 여기서 개행을 접는다.
            // 접을 게 없으면 값을 그대로 흘린다 — 텍스트를 건드리면 조합이 끊긴다.
            onValueChange = { value ->
                val folded = value.text.replace("\n", " ")
                onChange(
                    if (folded == value.text) {
                        value
                    } else {
                        value.copy(text = folded, selection = TextRange(folded.length))
                    },
                )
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

/** Figma `Card/Attributes` `799:14414` — 알림이 꺼져 있으면 시각 줄이 카드에서 빠진다. */
@Composable
private fun AttributesCard(
    minutes: Int?,
    remindAt: LocalTime?,
    onMinutesChange: (Int?) -> Unit,
    onReminderChange: (LocalTime?) -> Unit,
    onBeforeOpen: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(colors.background.basic),
    ) {
        AttributeRow(label = stringResource(R.string.chat_edit_estimate_label)) {
            Box {
                var wheelOpen by remember { mutableStateOf(false) }
                AttributePill(
                    icon = UntangleIcons.Time,
                    label = minutes?.let { estimateLabel(it) },
                    onClick = {
                        onBeforeOpen()
                        wheelOpen = !wheelOpen
                    },
                )
                if (wheelOpen) {
                    // 스크롤이 멎을 때마다 닫으면 값을 고르는 도중에 사라진다 — 확정은 값 반영뿐이고,
                    // 닫는 것은 바깥 탭이나 뒤로가기다.
                    EstimateWheelPopup(
                        minutes = minutes,
                        onSelect = onMinutesChange,
                        onDismissRequest = { wheelOpen = false },
                    )
                }
            }
        }

        FieldDivider()

        AttributeRow(label = stringResource(R.string.chat_edit_reminder_label)) {
            UntangleToggle(
                checked = remindAt != null,
                // 켤 때 다음 정각에서 시작한다 — 정본이 기본값을 정하지 않았고, 지난 시각을 실으면
                // 켜자마자 못 쓰는 값이 된다.
                onCheckedChange = { on ->
                    onReminderChange(
                        if (on) LocalTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(1) else null,
                    )
                },
            )
        }

        if (remindAt != null) {
            ReminderTimeRow(
                remindAt = remindAt,
                onSelect = onReminderChange,
                onBeforeOpen = onBeforeOpen,
            )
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
                start = CardPaddingH,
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

@Composable
private fun ReminderTimeRow(
    remindAt: LocalTime,
    onSelect: (LocalTime) -> Unit,
    onBeforeOpen: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = ReminderTimeIndent,
                end = UntangleTheme.dimens.space4,
                top = UntangleTheme.dimens.space1,
                bottom = UntangleTheme.dimens.space3,
            ),
    ) {
        Text(
            text = stringResource(R.string.chat_edit_reminder_time_label),
            style = UntangleTheme.typography.body1.copy(fontSize = 15.sp),
            color = colors.label.neutral,
            modifier = Modifier.weight(1f),
        )
        Box {
            var wheelOpen by remember { mutableStateOf(false) }
            AttributePill(
                icon = UntangleIcons.Alarm,
                label = reminderLabel(remindAt),
                onClick = {
                    onBeforeOpen()
                    wheelOpen = !wheelOpen
                },
            )
            if (wheelOpen) {
                ReminderWheelPopup(
                    time = remindAt,
                    onSelect = onSelect,
                    onDismissRequest = { wheelOpen = false },
                )
            }
        }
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
        horizontalArrangement = Arrangement.spacedBy(6.dp),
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
            modifier = Modifier.size(GlyphSize),
        )
        if (label != null) {
            Text(
                text = label,
                style = UntangleTheme.typography.body3.copy(fontSize = 15.sp),
                color = colors.label.normal,
            )
        }
    }
}

/** 행 순서는 화면 파티션일 뿐 — 카드가 실어 나르는 배열 순서(=실행 순서)를 재정렬하지 않는다. */
@Composable
private fun SubtaskCard(
    steps: List<SubtaskUiState>,
    onChange: (List<SubtaskUiState>) -> Unit,
    onDone: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(colors.background.basic)
            .padding(vertical = 6.dp),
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
                    onDone = onDone,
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
            .padding(horizontal = CardPaddingH, vertical = UntangleTheme.dimens.space2),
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
                style = UntangleTheme.typography.caption2.copy(fontSize = 13.sp),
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
            .padding(horizontal = CardPaddingH, vertical = 10.dp),
    ) {
        Icon(
            imageVector = UntangleIcons.Plus,
            contentDescription = null,
            tint = colors.label.assistive,
            modifier = Modifier.size(GlyphSize),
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
    onDone: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography

    // `null` = 읽기 모드. String이 아니라 [TextFieldValue]를 드는 이유: String 필드는 포커스를
    // 받을 때 selection이 0이라 커서가 텍스트 맨 앞에 붙는다.
    var editing by remember { mutableStateOf<TextFieldValue?>(null) }
    var hadFocus by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    val isEditing = editing != null
    LaunchedEffect(isEditing) {
        if (isEditing) focusRequester.requestFocus()
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CardPaddingH, vertical = 9.dp),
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
                keyboardActions = KeyboardActions(onDone = { onDone() }),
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
                    .pressScaleClickable(
                        onClick = {
                            editing = TextFieldValue(step.title, TextRange(step.title.length))
                        },
                    ),
            )
        }
    }
}

@Composable
private fun MemoCard(
    memo: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
) {
    val colors = UntangleTheme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(colors.background.basic)
            .padding(
                start = CardPaddingH,
                end = CardPaddingH,
                top = 14.dp,
                bottom = MemoBottomSpace,
            ),
    ) {
        Text(
            text = stringResource(R.string.chat_edit_memo_label),
            style = UntangleTheme.typography.caption1.copy(fontSize = 13.sp),
            color = colors.label.alternative,
        )
        UntangleTextField(
            value = memo,
            onValueChange = onChange,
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

/* ===== 휠 팝업 — feature ↛ feature라 feature:todo의 같은 형상을 여기서 다시 세운다 ===== */

private val WheelPopupHeight = 224.dp
private val WheelPopupPadding = 20.dp
private val EstimateColumnWidth = 108.dp
private val ReminderColumnWidth = 80.dp

private const val MAX_HOURS = 12
private val EstimateHourOptions: List<Int> = (0..MAX_HOURS).toList()

/** 5분 단위 — 시간 열이 따로 있으니 60분 이상은 여기 없다. */
private val EstimateMinuteOptions: List<Int> = (0 until 60 step 5).toList()

private val ClockHourOptions: List<Int> = (1..12).toList()
private val ClockMinuteOptions: List<Int> = (0..59).toList()

/**
 * 소요시간 Pill 앵커 팝업 — 시간·분 두 열. 둘 다 0이면 미설정(`null`)이다.
 *
 * 휠을 고정 크기로 감싸는 것이 `DropdownMenu`를 쓰기 위한 조건이다 — 메뉴 내부 `Column`이 강제하는
 * `width(IntrinsicSize.Max)`와 `verticalScroll(...)`이 그대로 내려가면 `LazyColumn`이 intrinsic 측정을
 * 지원하지 않아 크래시하고, 무제한 높이 측정이 휠의 `BoxWithConstraints`를 기본값으로 폴백시킨다.
 */
@Composable
private fun EstimateWheelPopup(
    minutes: Int?,
    onSelect: (Int?) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val total = minutes ?: 0
    val selectedHour = (total / 60).coerceIn(0, MAX_HOURS)
    // 눈금 밖의 값(AI가 채운 분)이 와도 휠이 첫 항목으로 튀지 않도록 가장 가까운 칸에 붙인다.
    val selectedMinute = EstimateMinuteOptions.minBy { kotlin.math.abs(it - total % 60) }

    fun emit(hour: Int, minute: Int) = onSelect((hour * 60 + minute).takeIf { it > 0 })

    WheelPopup(onDismissRequest = onDismissRequest) {
        WheelColumn(
            items = EstimateHourOptions,
            selected = selectedHour,
            onSelect = { emit(it, selectedMinute) },
            width = EstimateColumnWidth,
            label = { stringResource(R.string.chat_wheel_hours, it) },
        )
        WheelColumn(
            items = EstimateMinuteOptions,
            selected = selectedMinute,
            onSelect = { emit(selectedHour, it) },
            width = EstimateColumnWidth,
            label = { stringResource(R.string.chat_wheel_minutes, it) },
        )
    }
}

/**
 * 알림 시각 앵커 팝업 — 오전/오후·시·분 세 열. 알림을 끄는 결정은 이 팝업 밖(호출부 토글) 소관이라
 * 값 없음 상태는 여기서 표현하지 않는다.
 */
@Composable
private fun ReminderWheelPopup(
    time: LocalTime,
    onSelect: (LocalTime) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val isPm = isAfternoon(time)
    val selectedHour = clockHour12(time)
    val selectedMinute = time.minute

    fun emit(pm: Boolean, hour: Int, minute: Int) {
        val hour24 = when {
            pm && hour != 12 -> hour + 12
            !pm && hour == 12 -> 0
            else -> hour
        }
        onSelect(LocalTime.of(hour24, minute))
    }

    WheelPopup(onDismissRequest = onDismissRequest) {
        WheelColumn(
            items = listOf(false, true),
            selected = isPm,
            onSelect = { emit(it, selectedHour, selectedMinute) },
            width = ReminderColumnWidth,
            label = {
                stringResource(
                    if (it) R.string.chat_wheel_meridiem_pm else R.string.chat_wheel_meridiem_am,
                )
            },
        )
        WheelColumn(
            items = ClockHourOptions,
            selected = selectedHour,
            onSelect = { emit(isPm, it, selectedMinute) },
            width = ReminderColumnWidth,
            label = { stringResource(R.string.chat_wheel_hour_number, it) },
        )
        WheelColumn(
            items = ClockMinuteOptions,
            selected = selectedMinute,
            onSelect = { emit(isPm, selectedHour, it) },
            width = ReminderColumnWidth,
            label = { stringResource(R.string.chat_wheel_minute_two_digit, it) },
        )
    }
}

@Composable
private fun WheelPopup(
    onDismissRequest: () -> Unit,
    columns: @Composable () -> Unit,
) {
    DropdownMenu(
        expanded = true,
        onDismissRequest = onDismissRequest,
        shape = UntangleTheme.shapes.card,
        containerColor = UntangleTheme.colors.background.basic,
        tonalElevation = 0.dp,
        // 포커스를 가져가면 IME가 내려간다 — 입력 도중 칩을 눌러도 키보드가 유지돼야 한다.
        properties = PopupProperties(focusable = false),
    ) {
        Box(contentAlignment = Alignment.Center) {
            // 띠는 전 열에 걸쳐 하나다 — 열마다 그리면 가운데가 갈라져 보인다.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .wrapContentHeight()
                    .padding(horizontal = WheelPopupPadding / 2)
                    .height(UntangleWheelItemHeight)
                    .clip(UntangleTheme.shapes.pill)
                    .background(UntangleTheme.colors.background.gray),
            )
            Row(modifier = Modifier.padding(horizontal = WheelPopupPadding)) { columns() }
        }
    }
}

@Composable
private fun <T> WheelColumn(
    items: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    width: Dp,
    label: @Composable (T) -> String,
) {
    UntangleWheelPicker(
        items = items,
        selected = selected,
        onSelect = onSelect,
        modifier = Modifier.width(width).height(WheelPopupHeight),
        showHighlight = false,
    ) { item, isSelected ->
        Text(
            text = label(item),
            style = if (isSelected) UntangleTheme.typography.subtitle1 else UntangleTheme.typography.body2,
            color = if (isSelected) UntangleTheme.colors.label.strong else UntangleTheme.colors.label.alternative,
        )
    }
}

/** 12시간제 시 숫자 — 0시·12시가 둘 다 "12시"라 나머지 연산만으로는 나오지 않는다. */
private fun clockHour12(time: LocalTime): Int = (time.hour % 12).let { if (it == 0) 12 else it }

private fun isAfternoon(time: LocalTime): Boolean = time.hour >= 12

/** 알림 시각 표기의 정본 — 소비처는 이 함수를 부를 뿐 자체 포맷을 두지 않는다. */
@Composable
private fun reminderLabel(time: LocalTime): String = stringResource(
    if (isAfternoon(time)) R.string.chat_edit_reminder_time_pm else R.string.chat_edit_reminder_time_am,
    clockHour12(time),
    time.minute,
)
