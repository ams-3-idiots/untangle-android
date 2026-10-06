package com.untangle.feature.plan.presentation.component

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.AttributeChip
import com.untangle.core.ui.component.EstimatePickerChip
import com.untangle.core.ui.component.MemoToggleChip
import com.untangle.core.ui.component.clockHour12
import com.untangle.core.ui.component.isAfternoon
import com.untangle.feature.plan.R
import com.untangle.feature.plan.presentation.contract.state.PlanAddUiState
import com.untangle.feature.plan.presentation.util.RelativeDay
import com.untangle.feature.plan.presentation.util.relativeDay
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlanAddSheet(
    add: PlanAddUiState,
    onMinutesChange: (Int?) -> Unit,
    onScheduleConfirm: (LocalDate, LocalTime?, Int?) -> Unit,
    onSubmit: (title: String, memo: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var titleDraft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var memoDraft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var memoVisible by rememberSaveable { mutableStateOf(false) }
    var dateSheetOpen by rememberSaveable { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val titleFocus = remember { FocusRequester() }
    val memoFocus = remember { FocusRequester() }
    // 칩 탭만 세우는 1회성 요청 — memoVisible을 키로 쓰면 구성 변경 복원 때도 발화해 제목 포커스와 경합한다.
    var pendingMemoFocus by remember { mutableStateOf(false) }
    var pendingTitleFocus by remember { mutableStateOf(false) }

    LaunchedEffect(sheetState) {
        // 포커스는 시트 안착 후. 첫 프레임에 요청하면 IME가 진입 애니메이션과 겹쳐 시트가 출렁인다.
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
        // 핸들은 이 시트의 window 안에서 읽는다 — 바깥에서 읽으면 메인 window를 가리킨다.
        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        val windowInfo = LocalWindowInfo.current

        LaunchedEffect(pendingTitleFocus) {
            if (pendingTitleFocus) {
                // 날짜 시트 창이 사라지고 이 창이 포커스를 되찾은 뒤에 요청해야 키보드가 이 창에 붙는다.
                snapshotFlow { windowInfo.isWindowFocused }.first { it }
                titleFocus.requestFocus()
                keyboard?.show()
                pendingTitleFocus = false
            }
        }
        val closeDateSheet = {
            dateSheetOpen = false
            pendingTitleFocus = true
        }

        PlanAddSheetContent(
            add = add,
            title = titleDraft,
            onTitleChange = { titleDraft = it },
            memo = memoDraft,
            onMemoChange = { memoDraft = it },
            memoVisible = memoVisible,
            onMemoToggle = {
                memoVisible = !memoVisible
                // 접을 때 포커스를 제목으로 넘긴다 — 사라진 필드와 함께 포커스를 죽이면 IME가 접혔다 다시 올라온다.
                if (memoVisible) pendingMemoFocus = true else titleFocus.requestFocus()
            },
            titleFocus = titleFocus,
            memoFocus = memoFocus,
            onMinutesChange = onMinutesChange,
            onDateClick = {
                keyboard?.hide()
                focusManager.clearFocus(force = true)
                dateSheetOpen = true
            },
            onSubmit = {
                val trimmed = titleDraft.text.trim()
                if (trimmed.isNotEmpty()) onSubmit(trimmed, memoDraft.text)
            },
        )
        if (dateSheetOpen) {
            DateSheet(
                day = add.day,
                startTime = add.startTime,
                remindBeforeMinutes = add.remindBeforeMinutes,
                today = add.today,
                onConfirm = { day, time, remindBeforeMinutes ->
                    onScheduleConfirm(day, time, remindBeforeMinutes)
                    closeDateSheet()
                },
                onDismiss = closeDateSheet,
            )
        }
    }
}

@Composable
private fun PlanAddSheetContent(
    add: PlanAddUiState,
    title: TextFieldValue,
    onTitleChange: (TextFieldValue) -> Unit,
    memo: TextFieldValue,
    onMemoChange: (TextFieldValue) -> Unit,
    memoVisible: Boolean,
    onMemoToggle: () -> Unit,
    titleFocus: FocusRequester,
    memoFocus: FocusRequester,
    onMinutesChange: (Int?) -> Unit,
    onDateClick: () -> Unit,
    onSubmit: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    Column(modifier = Modifier.imePadding().padding(top = dimens.space3)) {
        UntangleTextField(
            value = title,
            onValueChange = onTitleChange,
            placeholder = stringResource(R.string.plan_add_sheet_title_placeholder),
            textStyle = UntangleTheme.typography.title2.copy(
                fontWeight = FontWeight.Medium,
                color = colors.label.strong,
            ),
            backgroundColor = Color.Transparent,
            contentPadding = PaddingValues(0.dp),
            cursorColor = colors.label.strong,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            focusRequester = titleFocus,
            modifier = Modifier.fillMaxWidth(),
        )

        if (memoVisible) {
            Spacer(Modifier.height(dimens.space2))
            UntangleTextField(
                value = memo,
                onValueChange = onMemoChange,
                placeholder = stringResource(R.string.plan_memo),
                textStyle = UntangleTheme.typography.body4.copy(
                    fontSize = 15.sp,
                    color = colors.label.neutral,
                ),
                backgroundColor = Color.Transparent,
                contentPadding = PaddingValues(0.dp),
                singleLine = false,
                focusRequester = memoFocus,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(dimens.space4))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.space2),
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                item {
                    AttributeChip(
                        label = dayChipLabel(add),
                        icon = UntangleIcons.Calendar,
                        onClick = onDateClick,
                        background = colors.background.gray,
                        contentColor = colors.label.neutral,
                        textStyle = UntangleTheme.typography.label1,
                    )
                }
                item {
                    EstimatePickerChip(
                        minutes = add.estimatedMinutes,
                        reflectValue = true,
                        onSelect = onMinutesChange,
                    )
                }
                item {
                    MemoToggleChip(
                        hasMemo = memoVisible || memo.text.isNotBlank(),
                        onClick = onMemoToggle,
                    )
                }
            }
            UntangleIconButton(
                icon = UntangleIcons.Send,
                onClick = onSubmit,
                contentDescription = stringResource(R.string.plan_add_sheet_cd_submit),
                style = UntangleIconButtonStyle.Solid,
                enabled = title.text.isNotBlank(),
            )
        }
    }
}

@Composable
internal fun dayLabel(day: LocalDate, today: LocalDate): String = when (relativeDay(day, today)) {
    RelativeDay.YESTERDAY -> stringResource(R.string.plan_add_day_yesterday)
    RelativeDay.TODAY -> stringResource(R.string.plan_day_today)
    RelativeDay.TOMORROW -> stringResource(R.string.plan_add_day_tomorrow)
    null -> stringResource(R.string.plan_add_day_month_day, day.monthValue, day.dayOfMonth)
}

@Composable
private fun dayChipLabel(add: PlanAddUiState): String {
    val day = dayLabel(add.day, add.today)
    val time = add.startTime ?: return day
    return stringResource(R.string.plan_add_day_with_time, day, clockLabel(time))
}

@Composable
internal fun clockLabel(time: LocalTime): String =
    stringResource(clockLabelRes(time), clockHour12(time), time.minute)

internal fun Context.clockLabel(time: LocalTime): String =
    getString(clockLabelRes(time), clockHour12(time), time.minute)

private fun clockLabelRes(time: LocalTime): Int =
    if (isAfternoon(time)) R.string.plan_time_pm else R.string.plan_time_am

private val PreviewDay: LocalDate = LocalDate.of(2026, 9, 29)

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun PlanAddSheetEmptyPreview() {
    UntangleTheme {
        Column(modifier = Modifier.padding(horizontal = 22.dp)) {
            PlanAddSheetContent(
                add = PlanAddUiState(day = PreviewDay, today = PreviewDay),
                title = TextFieldValue(),
                onTitleChange = {},
                memo = TextFieldValue(),
                onMemoChange = {},
                memoVisible = false,
                onMemoToggle = {},
                titleFocus = remember { FocusRequester() },
                memoFocus = remember { FocusRequester() },
                onMinutesChange = {},
                onDateClick = {},
                onSubmit = {},
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun PlanAddSheetFilledPreview() {
    UntangleTheme {
        Column(modifier = Modifier.padding(horizontal = 22.dp)) {
            PlanAddSheetContent(
                add = PlanAddUiState(
                    day = PreviewDay,
                    today = PreviewDay,
                    startTime = LocalTime.of(14, 0),
                    estimatedMinutes = 30,
                ),
                title = TextFieldValue("은행 들르기"),
                onTitleChange = {},
                memo = TextFieldValue("신분증 챙기기"),
                onMemoChange = {},
                memoVisible = true,
                onMemoToggle = {},
                titleFocus = remember { FocusRequester() },
                memoFocus = remember { FocusRequester() },
                onMinutesChange = {},
                onDateClick = {},
                onSubmit = {},
            )
        }
    }
}
