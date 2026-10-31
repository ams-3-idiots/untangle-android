package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.untangle.core.common.time.defaultReminderTime
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.designsystem.theme.UntangleTypography
import com.untangle.core.ui.R
import java.time.LocalTime

private val EditSheetRowHeight = 41.dp

class ScheduleRowSpec internal constructor(
    internal val height: Dp,
    internal val labelStyle: (UntangleTypography) -> TextStyle,
    internal val glyphEndInset: Dp,
    /** 알림 메뉴 오른쪽 끝에서 줄 오른쪽 끝까지. */
    internal val menuEndInset: Dp,
    /** 줄과 알림 메뉴 사이. */
    internal val menuGap: Dp,
    /** DropdownMenu는 위로 뒤집을 때 y 오프셋을 반전하지 않아, 위로 띄울 표면은 부호를 직접 뒤집는다. */
    internal val isMenuAbove: Boolean,
)

// 글리프 슬롯의 좌우 여유를 빼야 글리프 끝이 glyphEndInset에 맞는다.
private val ScheduleRowSpec.endPadding: Dp
    @Composable
    @ReadOnlyComposable
    get() = glyphEndInset - (UntangleTheme.dimens.space8 - UntangleIconSize.small) / 2

internal val DateSheetRowSpec: ScheduleRowSpec
    @Composable
    @ReadOnlyComposable
    get() = ScheduleRowSpec(
        height = UntangleTheme.dimens.space13,
        labelStyle = { it.body2 },
        glyphEndInset = UntangleTheme.dimens.space5,
        menuEndInset = 0.dp,
        menuGap = UntangleTheme.dimens.space2,
        isMenuAbove = true,
    )

/** Figma M-2~M-5 `1745:43652`. */
val EditSheetRowSpec: ScheduleRowSpec
    @Composable
    @ReadOnlyComposable
    get() = ScheduleRowSpec(
        height = EditSheetRowHeight,
        labelStyle = { it.body1 },
        glyphEndInset = UntangleTheme.dimens.space4,
        menuEndInset = 0.dp,
        menuGap = UntangleTheme.dimens.space2,
        isMenuAbove = false,
    )

private val MenuWidth = 240.dp

private const val MINUTE_STEP = 5
private const val MINUTES_PER_HOUR = 60
private const val REMINDER_WHEEL_MAX_HOURS = 23

@Composable
fun ScheduleRow(
    label: String,
    value: String,
    labelColor: Color,
    modifier: Modifier = Modifier,
    valueColor: Color = UntangleTheme.colors.label.secondary,
    spec: ScheduleRowSpec = DateSheetRowSpec,
    trailing: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(spec.height)
            .padding(start = UntangleTheme.dimens.space5, end = spec.endPadding),
    ) {
        Text(
            text = label,
            style = spec.labelStyle(UntangleTheme.typography),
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
fun ScheduleTrailingGlyph(
    icon: ImageVector,
    tint: Color = UntangleTheme.colors.label.secondary,
    contentDescription: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(UntangleTheme.dimens.space8)
            .then(if (onClick != null) Modifier.pressScaleClickable(onClick = onClick) else Modifier),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(UntangleIconSize.small),
        )
    }
}

/** [enabled]가 false면(날짜 없는 초안) 흐리게 그리고 누를 수 없다 — 눌러도 시각이 채워지지 않아 휠 열림만 남는다. */
@Composable
fun StartTimeRow(
    startTime: LocalTime?,
    spec: ScheduleRowSpec = DateSheetRowSpec,
    onBeforeOpen: () -> Unit = {},
    enabled: Boolean = true,
    onChange: (LocalTime?) -> Unit,
) {
    val colors = UntangleTheme.colors
    var wheelOpen by remember { mutableStateOf(false) }

    ScheduleRow(
        label = stringResource(R.string.ui_schedule_time),
        value = startTime?.let { clockLabel(it) } ?: stringResource(R.string.ui_none),
        labelColor = if (enabled) colors.label.strong else colors.label.assistive,
        valueColor = if (enabled) colors.label.secondary else colors.label.assistive,
        spec = spec,
        modifier = if (enabled) {
            Modifier.pressScaleClickable(
                onClick = {
                    onBeforeOpen()
                    // 휠을 연 순간 시간 줄에 값이 보여야 해서 시각이 없으면 먼저 채운다. 시계는 이 클릭에서만 읽는다.
                    if (startTime == null) onChange(defaultWheelTime())
                    wheelOpen = true
                },
                pressedScale = UntangleDimens.PRESS_SCALE_CARD,
            )
        } else {
            Modifier
        },
    ) {
        // 휠은 DropdownMenu라 이 Box가 앵커다.
        Box {
            if (startTime == null) {
                ScheduleTrailingGlyph(
                    icon = UntangleIcons.ArrowRight,
                    tint = if (enabled) colors.label.secondary else colors.label.assistive,
                )
            } else {
                ScheduleTrailingGlyph(
                    icon = UntangleIcons.X,
                    tint = colors.priorityHigh.strong,
                    contentDescription = stringResource(R.string.ui_schedule_cd_clear_time),
                    onClick = {
                        onChange(null)
                        wheelOpen = false
                    },
                )
                if (wheelOpen) {
                    ClockWheelPopup(
                        time = startTime,
                        onSelect = onChange,
                        onDismissRequest = { wheelOpen = false },
                        minuteStep = MINUTE_STEP,
                    )
                }
            }
        }
    }
}

/** [actualTime]은 [minutesBefore]를 메뉴 간격으로 말할 수 없을 때(범위 밖 간격, 시작 시각 없는 옛 알림)만 쓰인다. */
@Composable
fun ReminderRow(
    startTime: LocalTime?,
    minutesBefore: Int?,
    actualTime: LocalTime?,
    onChange: (Int?) -> Unit,
    spec: ScheduleRowSpec = DateSheetRowSpec,
    onBeforeOpen: () -> Unit = {},
) {
    val colors = UntangleTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    // 휠 열림을 간격이 CUSTOM인지에서 파생하면 휠에서 30분에 멈추는 순간 팝업이 닫힌다.
    var wheelOpen by remember { mutableStateOf(false) }
    // 휠 위치의 출처 — onChange가 ViewModel을 거쳐 늦게 돌아와도 휠이 옛 값에 서지 않는다.
    var wheelMinutes by remember { mutableIntStateOf(0) }
    var permissionDialogOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val option = reminderOptionOf(minutesBefore)
    val interval = minutesBefore?.takeIf { option != null }
    val hasValue = interval != null || actualTime != null
    val dim = startTime == null && !hasValue

    ScheduleRow(
        label = stringResource(R.string.ui_schedule_reminder),
        value = when {
            interval != null -> reminderLabel(interval)
            actualTime != null -> clockLabel(actualTime)
            else -> stringResource(R.string.ui_none)
        },
        labelColor = if (dim) colors.label.assistive else colors.label.strong,
        valueColor = if (dim) colors.label.assistive else colors.label.secondary,
        spec = spec,
        modifier = if (startTime != null) {
            Modifier.pressScaleClickable(
                onClick = {
                    onBeforeOpen()
                    // 알림이 꺼진 채 정하면 울리지 않는 알림이 남는다 — 메뉴 대신 OS 설정으로 안내한다.
                    if (context.areNotificationsEnabled()) menuOpen = true else permissionDialogOpen = true
                },
                pressedScale = UntangleDimens.PRESS_SCALE_CARD,
            )
        } else {
            Modifier
        },
    ) {
        // 메뉴와 휠은 DropdownMenu라 이 Box가 앵커다.
        Box {
            if (hasValue) {
                ScheduleTrailingGlyph(
                    icon = UntangleIcons.X,
                    tint = colors.priorityHigh.strong,
                    contentDescription = stringResource(R.string.ui_schedule_cd_clear_reminder),
                    onClick = { onChange(null) },
                )
            } else {
                ScheduleTrailingGlyph(
                    icon = UntangleIcons.ArrowRight,
                    tint = if (dim) colors.label.assistive else colors.label.secondary,
                )
            }
            ReminderMenu(
                expanded = menuOpen,
                spec = spec,
                selected = if (interval == null && actualTime != null) null else option,
                onSelect = { picked ->
                    menuOpen = false
                    if (picked == ReminderOption.CUSTOM) {
                        wheelMinutes = if (option == ReminderOption.CUSTOM) minutesBefore ?: 0 else 0
                        // 휠은 멈출 때만 값을 내보내서, 값을 채우지 않고 열었다 닫으면 선택이 남지 않는다.
                        if (option != ReminderOption.CUSTOM) onChange(0)
                        wheelOpen = true
                    } else {
                        onChange(picked.minutesBefore)
                    }
                },
                onDismiss = { menuOpen = false },
            )
            if (permissionDialogOpen) {
                NotificationPermissionDialog(onDismissRequest = { permissionDialogOpen = false })
            }
            if (wheelOpen) {
                DurationWheelPopup(
                    minutes = wheelMinutes,
                    maxHours = REMINDER_WHEEL_MAX_HOURS,
                    minMinutes = 0,
                    onSelect = {
                        wheelMinutes = it
                        onChange(it)
                    },
                    onDismissRequest = { wheelOpen = false },
                    minuteStep = 1,
                    horizontalPadding = UntangleTheme.dimens.space3,
                )
            }
        }
    }
}

@Composable
private fun ReminderMenu(
    expanded: Boolean,
    spec: ScheduleRowSpec,
    selected: ReminderOption?,
    onSelect: (ReminderOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.width(MenuWidth),
        // 앵커는 오른쪽 글리프 슬롯이다.
        offset = DpOffset(
            x = -(MenuWidth - UntangleTheme.dimens.space8) + spec.endPadding - spec.menuEndInset,
            y = ((spec.height - UntangleTheme.dimens.space8) / 2 + spec.menuGap) *
                if (spec.isMenuAbove) -1f else 1f,
        ),
        shape = UntangleTheme.shapes.card,
        containerColor = colors.background.basic,
        tonalElevation = 0.dp,
    ) {
        ReminderOption.entries.forEach { option ->
            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = menuLabel(option),
                            style = UntangleTheme.typography.body1,
                            color = colors.label.strong,
                            modifier = Modifier.weight(1f),
                        )
                        when {
                            option == selected -> Icon(
                                imageVector = UntangleIcons.Check,
                                contentDescription = null,
                                tint = colors.primary.strong,
                                modifier = Modifier.size(UntangleIconSize.medium),
                            )
                            option == ReminderOption.CUSTOM -> Icon(
                                imageVector = UntangleIcons.ArrowRight,
                                contentDescription = null,
                                tint = colors.label.secondary,
                                modifier = Modifier.size(UntangleIconSize.small),
                            )
                        }
                    }
                },
                // 메뉴 좌우 안쪽 여백 8dp를 항목 바깥에 두어 눌림 영역을 224dp로 맞춘다.
                modifier = Modifier.padding(horizontal = UntangleTheme.dimens.space2),
                contentPadding = PaddingValues(horizontal = UntangleTheme.dimens.space3),
                onClick = { onSelect(option) },
            )
        }
    }
}

@Composable
private fun menuLabel(option: ReminderOption): String {
    val minutes = option.minutesBefore
    return when {
        option == ReminderOption.NONE -> stringResource(R.string.ui_none)
        minutes == null -> stringResource(R.string.ui_reminder_custom)
        else -> reminderLabel(minutes)
    }
}

@Composable
private fun reminderLabel(minutes: Int): String = when {
    minutes == 0 -> stringResource(R.string.ui_reminder_on_time)
    minutes == ReminderOption.DAY_BEFORE.minutesBefore -> stringResource(R.string.ui_reminder_day_before)
    else -> stringResource(R.string.ui_reminder_duration_before, durationLabel(minutes))
}

private fun defaultWheelTime(): LocalTime {
    val time = defaultReminderTime()
    return time.withMinute(time.minute / MINUTE_STEP * MINUTE_STEP)
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun ScheduleRowsPreview() {
    UntangleTheme {
        Column(modifier = Modifier.background(UntangleTheme.colors.background.basic)) {
            ReminderRow(startTime = LocalTime.of(14, 0), minutesBefore = 90, actualTime = null, onChange = {})
            ReminderRow(startTime = null, minutesBefore = null, actualTime = LocalTime.of(9, 30), onChange = {})
            ReminderRow(startTime = null, minutesBefore = null, actualTime = null, onChange = {})
        }
    }
}
