package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.common.time.atWallClock
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.launch

private val HeaderButtonSize = 44.dp

// 핸들 영역이 헤더 원 위쪽 여백을 겸한다.
private val HandleHeight = 5.dp

private const val DAYS_PER_WEEK = 7

/** [onClear]를 넘기고 [day]가 있으면 빠른 선택의 "오늘" 자리에 "없음"을 두고, 누르면 [onClear]를 부르고 닫힌다. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateSheet(
    day: LocalDate?,
    startTime: LocalTime?,
    remindBeforeMinutes: Int?,
    today: LocalDate,
    onConfirm: (LocalDate, LocalTime?, Int?) -> Unit,
    onDismiss: () -> Unit,
    onClear: (() -> Unit)? = null,
) {
    val colors = UntangleTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable(stateSaver = DateSheetDraft.Saver) {
        mutableStateOf(DateSheetDraft(day, startTime, remindBeforeMinutes))
    }
    var monthIndex by rememberSaveable { mutableIntStateOf((day ?: today).monthIndex()) }

    // 결과를 먼저 알리면 호출자가 이 시트를 걷어내 내려가는 애니메이션 없이 사라진다.
    fun slideOutThen(action: () -> Unit) {
        scope.launch {
            sheetState.hide()
            action()
        }
    }

    fun confirm(result: DateSheetDraft) {
        val confirmedDay = result.day ?: return
        slideOutThen { onConfirm(confirmedDay, result.startTime, result.remindBeforeMinutes) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = UntangleTheme.shapes.card.copy(
            bottomStart = ZeroCornerSize,
            bottomEnd = ZeroCornerSize,
        ),
        containerColor = colors.background.gray,
        contentColor = colors.label.strong,
        scrimColor = colors.scrim,
        dragHandle = { DateSheetHandle() },
    ) {
        DateSheetContent(
            draft = draft,
            month = monthOf(monthIndex),
            today = today,
            onClose = { slideOutThen(onDismiss) },
            onConfirm = { confirm(draft) },
            onClear = onClear?.takeIf { day != null }?.let { clear -> { slideOutThen(clear) } },
            onQuickPick = { date ->
                val picked = draft.copy(day = date)
                draft = picked
                confirm(picked)
            },
            onPickDay = { draft = draft.copy(day = it) },
            onPrevMonth = { monthIndex-- },
            onNextMonth = { monthIndex++ },
            onStartTimeChange = { time -> draft = time?.let(draft::setStartTime) ?: draft.clearStartTime() },
            onRemindChange = { draft = draft.setRemindBefore(it) },
        )
    }
}

@Composable
private fun DateSheetContent(
    draft: DateSheetDraft,
    month: YearMonth,
    today: LocalDate,
    onClose: () -> Unit,
    onConfirm: () -> Unit,
    onClear: (() -> Unit)?,
    onQuickPick: (LocalDate) -> Unit,
    onPickDay: (LocalDate) -> Unit,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onStartTimeChange: (LocalTime?) -> Unit,
    onRemindChange: (Int?) -> Unit,
) {
    val dimens = UntangleTheme.dimens

    Column {
        DateSheetHeader(canConfirm = draft.canConfirm, onClose = onClose, onConfirm = onConfirm)
        Column(
            verticalArrangement = Arrangement.spacedBy(dimens.space3),
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = dimens.space4, end = dimens.space4, top = dimens.space1, bottom = dimens.space6),
        ) {
            QuickPickCard(today = today, onPick = onQuickPick, onClear = onClear)
            CalendarCard(
                draft = draft,
                month = month,
                today = today,
                onPick = onPickDay,
                onPrevMonth = onPrevMonth,
                onNextMonth = onNextMonth,
            )
            TimeCard(
                startTime = draft.startTime,
                remindBeforeMinutes = draft.remindBeforeMinutes,
                day = draft.day,
                onStartTimeChange = onStartTimeChange,
                onRemindChange = onRemindChange,
            )
        }
    }
}

@Composable
private fun DateSheetHandle() {
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.height(UntangleTheme.dimens.space7),
    ) {
        Box(
            modifier = Modifier
                .padding(top = UntangleTheme.dimens.space2)
                .size(width = UntangleTheme.dimens.space9, height = HandleHeight)
                .clip(UntangleTheme.shapes.pill)
                .background(UntangleTheme.colors.label.assistive),
        )
    }
}

@Composable
private fun DateSheetHeader(
    canConfirm: Boolean,
    onClose: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = dimens.space5, end = dimens.space5, bottom = dimens.space4),
    ) {
        HeaderCircleButton(
            icon = UntangleIcons.X,
            contentDescription = stringResource(R.string.ui_cd_close),
            background = colors.background.basic,
            tint = colors.label.strong,
            enabled = true,
            onClick = onClose,
        )
        Text(
            text = stringResource(R.string.ui_date),
            style = UntangleTheme.typography.title3,
            color = colors.label.strong,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        HeaderCircleButton(
            icon = UntangleIcons.Check,
            contentDescription = stringResource(R.string.ui_date_sheet_cd_confirm),
            background = if (canConfirm) colors.primary.normal else colors.label.assistive,
            tint = colors.staticWhite,
            enabled = canConfirm,
            onClick = onConfirm,
        )
    }
}

@Composable
private fun HeaderCircleButton(
    icon: ImageVector,
    contentDescription: String,
    background: Color,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    UntangleIconCircle(
        modifier = Modifier.pressScaleClickable(onClick = onClick, enabled = enabled),
        backgroundColor = background,
        contentColor = tint,
        size = HeaderButtonSize,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(UntangleIconSize.medium),
        )
    }
}

@Composable
private fun SheetCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.card)
            .background(UntangleTheme.colors.background.basic),
    ) {
        content()
    }
}

@Composable
private fun RowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = UntangleTheme.dimens.space5)
            .height(UntangleTheme.dimens.hairline)
            .background(UntangleTheme.colors.line.light),
    )
}

@Composable
private fun QuickPickCard(
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
    onClear: (() -> Unit)?,
) {
    // 날짜가 null인 줄이 "없음"이다.
    val options = listOf(
        if (onClear != null) {
            stringResource(R.string.ui_none) to null
        } else {
            stringResource(R.string.ui_date_sheet_today) to today
        },
        stringResource(R.string.ui_date_sheet_tomorrow) to today.plusDays(1),
        stringResource(R.string.ui_date_sheet_next_week) to nextWeekStart(today),
    )
    SheetCard {
        options.forEachIndexed { index, (label, date) ->
            if (index > 0) RowDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .pressScaleClickable(
                        onClick = { if (date != null) onPick(date) else onClear?.invoke() },
                        pressedScale = UntangleDimens.PRESS_SCALE_CARD,
                    )
                    .fillMaxWidth()
                    .height(UntangleTheme.dimens.space13)
                    .padding(horizontal = UntangleTheme.dimens.space5),
            ) {
                Text(
                    text = label,
                    style = UntangleTheme.typography.body2,
                    color = UntangleTheme.colors.label.strong,
                    modifier = Modifier.weight(1f),
                )
                if (date != null) {
                    Text(
                        text = stringResource(date.dayOfWeek.labelRes()),
                        style = UntangleTheme.typography.body4,
                        color = UntangleTheme.colors.label.secondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarCard(
    draft: DateSheetDraft,
    month: YearMonth,
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
) {
    val dimens = UntangleTheme.dimens
    val weeks = remember(month) { weeksOf(month) }

    SheetCard {
        Column(
            verticalArrangement = Arrangement.spacedBy(dimens.space2),
            modifier = Modifier.padding(horizontal = dimens.space3, vertical = dimens.space4),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dimens.space5)
                    .padding(horizontal = dimens.space2),
            ) {
                Text(
                    text = stringResource(R.string.ui_date_sheet_year_month, month.year, month.monthValue),
                    style = UntangleTheme.typography.subtitle1,
                    color = UntangleTheme.colors.label.strong,
                    // 줄 높이(24sp)가 행 높이보다 커서, 글자 배율이 오르면 행에 맞춰 측정한 글자의 아래가 잘린다.
                    modifier = Modifier.weight(1f).wrapContentHeight(unbounded = true),
                )
                MonthArrow(
                    icon = UntangleIcons.ArrowLeft,
                    contentDescription = stringResource(R.string.ui_date_sheet_cd_prev_month),
                    onClick = onPrevMonth,
                )
                Spacer(modifier = Modifier.width(dimens.space7))
                MonthArrow(
                    icon = UntangleIcons.ArrowRight,
                    contentDescription = stringResource(R.string.ui_date_sheet_cd_next_month),
                    onClick = onNextMonth,
                )
            }
            Row(modifier = Modifier.fillMaxWidth().height(dimens.space4)) {
                for (weekday in weeks.first()) {
                    Text(
                        text = stringResource(weekday.dayOfWeek.labelRes()),
                        style = UntangleTheme.typography.caption1,
                        color = UntangleTheme.colors.label.secondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            for (week in weeks) {
                Row(modifier = Modifier.fillMaxWidth().height(dimens.space10)) {
                    for (date in week) {
                        DayCircle(
                            day = date.dayOfMonth,
                            selected = date == draft.day,
                            isToday = date == today,
                            isOutsideMonth = YearMonth.from(date) != month,
                            description = stringResource(
                                R.string.ui_date_sheet_cd_day,
                                date.monthValue,
                                date.dayOfMonth,
                                stringResource(date.dayOfWeek.labelRes()),
                            ),
                            onClick = { onPick(date) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthArrow(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = UntangleTheme.colors.label.secondary,
        modifier = Modifier
            .size(UntangleIconSize.medium)
            .pressScaleClickable(onClick = onClick),
    )
}

@Composable
private fun TimeCard(
    startTime: LocalTime?,
    remindBeforeMinutes: Int?,
    day: LocalDate?,
    onStartTimeChange: (LocalTime?) -> Unit,
    onRemindChange: (Int?) -> Unit,
) {
    val actualRemindTime = if (day != null && startTime != null && remindBeforeMinutes != null &&
        reminderOptionOf(remindBeforeMinutes) == null
    ) {
        day.atWallClock(startTime).minus(Duration.ofMinutes(remindBeforeMinutes.toLong())).toWallClockTime()
    } else {
        null
    }

    SheetCard {
        StartTimeRow(startTime = startTime, onChange = onStartTimeChange)
        RowDivider()
        ReminderRow(
            startTime = startTime,
            minutesBefore = remindBeforeMinutes,
            actualTime = actualRemindTime,
            onChange = onRemindChange,
        )
    }
}

private fun LocalDate.monthIndex(): Int = year * 12 + monthValue - 1

private fun monthOf(index: Int): YearMonth = YearMonth.of(index / 12, index % 12 + 1)

private fun weeksOf(month: YearMonth): List<List<LocalDate>> {
    val first = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val last = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    return generateSequence(first) { it.plusWeeks(1) }
        .takeWhile { !it.isAfter(last) }
        .map { monday -> List(DAYS_PER_WEEK) { monday.plusDays(it.toLong()) } }
        .toList()
}

private val PreviewToday: LocalDate = LocalDate.of(2026, 9, 29)

@Composable
private fun DateSheetPreviewContent(draft: DateSheetDraft, onClear: (() -> Unit)? = null) {
    UntangleTheme {
        Column(modifier = Modifier.background(UntangleTheme.colors.background.gray)) {
            DateSheetContent(
                draft = draft,
                month = YearMonth.from(draft.day ?: PreviewToday),
                today = PreviewToday,
                onClose = {},
                onConfirm = {},
                onClear = onClear,
                onQuickPick = {},
                onPickDay = {},
                onPrevMonth = {},
                onNextMonth = {},
                onStartTimeChange = {},
                onRemindChange = {},
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun DateSheetNoStartTimePreview() {
    DateSheetPreviewContent(DateSheetDraft(day = PreviewToday, startTime = null, remindBeforeMinutes = null))
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun DateSheetClearablePreview() {
    DateSheetPreviewContent(
        DateSheetDraft(day = PreviewToday.plusDays(1), startTime = null, remindBeforeMinutes = null),
        onClear = {},
    )
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun DateSheetWithStartTimePreview() {
    DateSheetPreviewContent(
        DateSheetDraft(day = PreviewToday.plusDays(3), startTime = LocalTime.of(14, 0), remindBeforeMinutes = null),
    )
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun DateSheetPastDayPreview() {
    DateSheetPreviewContent(
        DateSheetDraft(day = PreviewToday.minusDays(2), startTime = null, remindBeforeMinutes = null),
    )
}
