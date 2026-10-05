package com.untangle.feature.plan.presentation.component

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import com.untangle.core.common.time.defaultReminderTime
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.ClockWheelPopup
import com.untangle.feature.plan.R
import com.untangle.feature.plan.presentation.util.DateSheetDraft
import com.untangle.feature.plan.presentation.util.nextWeekStart
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.launch

// 팔레트에 대응하는 시맨틱 슬롯이 없는 Figma 값(Gray500)이다.
private val SecondaryColor = Color(0xFF8C8CA0)

private val HeaderButtonSize = 44.dp
private val HeaderGlyphSize = 20.dp

// 그래버(위에서 8, 높이 5)와 그 아래 여백을 합쳐 헤더 원 위쪽 24dp를 채운다.
private val HandleAreaHeight = 24.dp
private val HandleTopPadding = 8.dp
private val HandleWidth = 36.dp
private val HandleHeight = 5.dp

private val RowHeight = 52.dp
private val RowPaddingH = 20.dp
private val WeekdayHeaderHeight = 16.dp
private val WeekRowHeight = 40.dp
private val MonthArrowSize = 20.dp
private val MonthArrowHitSize = 36.dp
private val TrailingGlyphSize = 16.dp
private val TrailingSlotSize = 32.dp

private const val MINUTE_STEP = 5
private const val DAYS_PER_WEEK = 7

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateSheet(
    day: LocalDate?,
    startTime: LocalTime?,
    remindBeforeMinutes: Int?,
    today: LocalDate,
    onConfirm: (LocalDate, LocalTime?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable(stateSaver = DateSheetDraft.Saver) {
        mutableStateOf(DateSheetDraft(day, startTime, remindBeforeMinutes))
    }
    var monthIndex by rememberSaveable { mutableIntStateOf((day ?: today).monthIndex()) }
    var wheelOpen by remember { mutableStateOf(false) }

    // 결과를 먼저 알리면 호출자가 이 시트를 걷어내 내려가는 애니메이션 없이 사라진다.
    fun slideOutThen(action: () -> Unit) {
        scope.launch {
            sheetState.hide()
            action()
        }
    }

    fun confirm(result: DateSheetDraft) {
        val confirmedDay = result.day ?: return
        slideOutThen { onConfirm(confirmedDay, result.startTime) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = UntangleTheme.shapes.sheet,
        containerColor = colors.background.gray,
        contentColor = colors.label.strong,
        scrimColor = colors.scrim,
        dragHandle = { DateSheetHandle() },
    ) {
        DateSheetContent(
            draft = draft,
            month = monthOf(monthIndex),
            today = today,
            wheelOpen = wheelOpen,
            onClose = { slideOutThen(onDismiss) },
            onConfirm = { confirm(draft) },
            onQuickPick = { date ->
                val picked = draft.pick(date, today)
                draft = picked
                confirm(picked)
            },
            onPickDay = { draft = draft.pick(it, today) },
            onPrevMonth = { monthIndex-- },
            onNextMonth = { monthIndex++ },
            onTimeClick = {
                // 휠을 연 순간 시간 줄에 값이 보여야 해서 시각이 없으면 먼저 채운다. 시계는 이 클릭에서만 읽는다.
                if (draft.startTime == null) draft = draft.setStartTime(defaultWheelTime())
                wheelOpen = true
            },
            onWheelSelect = { draft = draft.setStartTime(it) },
            onWheelDismiss = { wheelOpen = false },
            onClearTime = {
                draft = draft.clearStartTime()
                wheelOpen = false
            },
        )
    }
}

@Composable
private fun DateSheetContent(
    draft: DateSheetDraft,
    month: YearMonth,
    today: LocalDate,
    wheelOpen: Boolean,
    onClose: () -> Unit,
    onConfirm: () -> Unit,
    onQuickPick: (LocalDate) -> Unit,
    onPickDay: (LocalDate) -> Unit,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onTimeClick: () -> Unit,
    onWheelSelect: (LocalTime) -> Unit,
    onWheelDismiss: () -> Unit,
    onClearTime: () -> Unit,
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
            QuickPickCard(today = today, onPick = onQuickPick)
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
                wheelOpen = wheelOpen,
                onTimeClick = onTimeClick,
                onWheelSelect = onWheelSelect,
                onWheelDismiss = onWheelDismiss,
                onClear = onClearTime,
            )
        }
    }
}

@Composable
private fun DateSheetHandle() {
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.height(HandleAreaHeight),
    ) {
        Box(
            modifier = Modifier
                .padding(top = HandleTopPadding)
                .size(width = HandleWidth, height = HandleHeight)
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
            contentDescription = stringResource(R.string.plan_date_sheet_cd_close),
            background = colors.background.basic,
            tint = colors.label.strong,
            enabled = true,
            onClick = onClose,
        )
        Text(
            text = stringResource(R.string.plan_date_sheet_title),
            style = UntangleTheme.typography.title3,
            color = colors.label.strong,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        HeaderCircleButton(
            icon = UntangleIcons.Check,
            contentDescription = stringResource(R.string.plan_date_sheet_cd_confirm),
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
            modifier = Modifier.size(HeaderGlyphSize),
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
            .padding(horizontal = RowPaddingH)
            .height(UntangleTheme.dimens.hairline)
            .background(UntangleTheme.colors.line.light),
    )
}

@Composable
private fun QuickPickCard(
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
) {
    val options = listOf(
        stringResource(R.string.plan_add_day_today) to today,
        stringResource(R.string.plan_add_day_tomorrow) to today.plusDays(1),
        stringResource(R.string.plan_date_sheet_next_week) to nextWeekStart(today),
    )
    SheetCard {
        options.forEachIndexed { index, (label, date) ->
            if (index > 0) RowDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .pressScaleClickable(onClick = { onPick(date) }, pressedScale = UntangleDimens.PRESS_SCALE_CARD)
                    .fillMaxWidth()
                    .height(RowHeight)
                    .padding(horizontal = RowPaddingH),
            ) {
                Text(
                    text = label,
                    style = UntangleTheme.typography.body2,
                    color = UntangleTheme.colors.label.strong,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(date.dayOfWeek.labelRes()),
                    style = UntangleTheme.typography.body4,
                    color = SecondaryColor,
                )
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
                modifier = Modifier.fillMaxWidth().padding(horizontal = dimens.space2),
            ) {
                Text(
                    text = stringResource(R.string.plan_header_year_month, month.year, month.monthValue),
                    style = UntangleTheme.typography.subtitle1,
                    color = UntangleTheme.colors.label.strong,
                    modifier = Modifier.weight(1f),
                )
                MonthArrow(
                    icon = UntangleIcons.ArrowLeft,
                    contentDescription = stringResource(R.string.plan_date_sheet_cd_prev_month),
                    onClick = onPrevMonth,
                )
                MonthArrow(
                    icon = UntangleIcons.ArrowRight,
                    contentDescription = stringResource(R.string.plan_date_sheet_cd_next_month),
                    onClick = onNextMonth,
                )
            }
            Row(modifier = Modifier.fillMaxWidth().height(WeekdayHeaderHeight)) {
                for (weekday in weeks.first()) {
                    Text(
                        text = stringResource(weekday.dayOfWeek.labelRes()),
                        style = UntangleTheme.typography.caption1,
                        color = SecondaryColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            for (week in weeks) {
                Row(modifier = Modifier.fillMaxWidth().height(WeekRowHeight)) {
                    for (date in week) {
                        DayCircle(
                            day = date.dayOfMonth,
                            selected = date == draft.day,
                            isToday = date == today,
                            isPast = date.isBefore(today),
                            enabled = draft.isSelectable(date, today),
                            description = stringResource(
                                R.string.plan_week_cd_day,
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
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(MonthArrowHitSize).pressScaleClickable(onClick = onClick),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = SecondaryColor,
            modifier = Modifier.size(MonthArrowSize),
        )
    }
}

@Composable
private fun TimeCard(
    startTime: LocalTime?,
    wheelOpen: Boolean,
    onTimeClick: () -> Unit,
    onWheelSelect: (LocalTime) -> Unit,
    onWheelDismiss: () -> Unit,
    onClear: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val none = stringResource(R.string.plan_date_sheet_none)

    SheetCard {
        AttributeRow(
            label = stringResource(R.string.plan_date_sheet_time),
            value = startTime?.let { clockLabel(it) } ?: none,
            labelColor = colors.label.strong,
            valueColor = SecondaryColor,
            modifier = Modifier.pressScaleClickable(onClick = onTimeClick, pressedScale = UntangleDimens.PRESS_SCALE_CARD),
        ) {
            // 휠은 DropdownMenu라 이 앵커 Box 기준으로 열리고, 아래 공간이 모자라면 위로 뒤집힌다.
            Box {
                if (startTime == null) {
                    TrailingGlyph(icon = UntangleIcons.ArrowRight, tint = SecondaryColor)
                } else {
                    TrailingGlyph(
                        icon = UntangleIcons.X,
                        tint = colors.priorityHigh.strong,
                        contentDescription = stringResource(R.string.plan_date_sheet_cd_clear_time),
                        onClick = onClear,
                    )
                    if (wheelOpen) {
                        ClockWheelPopup(
                            time = startTime,
                            onSelect = onWheelSelect,
                            onDismissRequest = onWheelDismiss,
                            minuteStep = MINUTE_STEP,
                        )
                    }
                }
            }
        }
        RowDivider()
        val remindDim = startTime == null
        AttributeRow(
            label = stringResource(R.string.plan_date_sheet_remind),
            value = none,
            labelColor = if (remindDim) colors.label.assistive else colors.label.strong,
            valueColor = if (remindDim) colors.label.assistive else SecondaryColor,
        ) {
            TrailingGlyph(
                icon = UntangleIcons.ArrowRight,
                tint = if (remindDim) colors.label.assistive else SecondaryColor,
            )
        }
    }
}

@Composable
private fun AttributeRow(
    label: String,
    value: String,
    labelColor: Color,
    valueColor: Color,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(RowHeight)
            // 오른쪽 슬롯이 아이콘보다 넓어 그 여유만큼 끝 여백을 줄여 아이콘 위치를 20dp에 맞춘다.
            .padding(start = RowPaddingH, end = RowPaddingH - (TrailingSlotSize - TrailingGlyphSize) / 2),
    ) {
        Text(
            text = label,
            style = UntangleTheme.typography.body2,
            color = labelColor,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = UntangleTheme.typography.body4,
            color = valueColor,
        )
        trailing()
    }
}

@Composable
private fun TrailingGlyph(
    icon: ImageVector,
    tint: Color,
    contentDescription: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(TrailingSlotSize)
            .then(if (onClick != null) Modifier.pressScaleClickable(onClick = onClick) else Modifier),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(TrailingGlyphSize),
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

private fun defaultWheelTime(): LocalTime {
    val time = defaultReminderTime()
    return time.withMinute(time.minute / MINUTE_STEP * MINUTE_STEP)
}

@StringRes
private fun DayOfWeek.labelRes(): Int = when (this) {
    DayOfWeek.MONDAY -> R.string.plan_week_day_mon
    DayOfWeek.TUESDAY -> R.string.plan_week_day_tue
    DayOfWeek.WEDNESDAY -> R.string.plan_week_day_wed
    DayOfWeek.THURSDAY -> R.string.plan_week_day_thu
    DayOfWeek.FRIDAY -> R.string.plan_week_day_fri
    DayOfWeek.SATURDAY -> R.string.plan_week_day_sat
    DayOfWeek.SUNDAY -> R.string.plan_week_day_sun
}

private val PreviewToday: LocalDate = LocalDate.of(2026, 9, 29)

@Composable
private fun DateSheetPreviewContent(draft: DateSheetDraft) {
    UntangleTheme {
        Column(modifier = Modifier.background(UntangleTheme.colors.background.gray)) {
            DateSheetContent(
                draft = draft,
                month = YearMonth.from(draft.day ?: PreviewToday),
                today = PreviewToday,
                wheelOpen = false,
                onClose = {},
                onConfirm = {},
                onQuickPick = {},
                onPickDay = {},
                onPrevMonth = {},
                onNextMonth = {},
                onTimeClick = {},
                onWheelSelect = {},
                onWheelDismiss = {},
                onClearTime = {},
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
