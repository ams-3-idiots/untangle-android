package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R
import java.time.LocalTime

/**
 * 칩 넷이 좁은 기기에서도 한 줄에 남는 치수 — 넘치면 알림 칩만 아랫줄로 떨어진다.
 */
private val CHIP_PADDING_H = 10.dp
private val CHIP_PADDING_V = 8.dp
private val CHIP_GLYPH_SIZE = 18.dp

class PickerOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector,
    val iconTint: Color? = null,
)

/**
 * 정합 정본: Figma [Component] Btn/Time `182:12050`.
 * `UntangleChip` 아톰이 아니라 토큰 조합인 이유는 아톰의 고정 style enum이 상태별 채움을
 * 표현하지 못하기 때문이다(아톰 API 변경 없이는).
 */
@Composable
private fun AttributeChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    background: Color,
    contentColor: Color,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = modifier
            .pressScaleClickable(onClick = onClick)
            .clip(UntangleTheme.shapes.pill)
            .background(background)
            .then(
                if (borderColor != null) {
                    Modifier.border(UntangleTheme.dimens.hairline, borderColor, UntangleTheme.shapes.pill)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = CHIP_PADDING_H, vertical = CHIP_PADDING_V),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(CHIP_GLYPH_SIZE),
        )
        Text(text = label, color = contentColor, style = textStyle)
    }
}

/** 정합 정본: Figma [Component] Window `180:10727` · `765:16803`. */
@Composable
fun <T> AttributeDropdownMenu(
    expanded: Boolean,
    options: List<PickerOption<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val selectedCd = stringResource(R.string.ui_dropdown_cd_selected)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = UntangleTheme.shapes.card,
        containerColor = colors.background.basic,
        tonalElevation = 0.dp,
        // 포커스를 가져가면 IME가 내려간다 — 입력 도중 칩을 눌러도 키보드가 유지돼야 한다.
        properties = PopupProperties(focusable = false),
    ) {
        options.forEach { option ->
            val isSelected = option.value == selected
            DropdownMenuItem(
                text = { Text(option.label, style = UntangleTheme.typography.label2, color = colors.label.neutral) },
                leadingIcon = {
                    Icon(
                        imageVector = option.icon,
                        contentDescription = null,
                        tint = option.iconTint ?: colors.label.neutral,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = {
                    if (isSelected) {
                        Icon(
                            imageVector = UntangleIcons.Check,
                            contentDescription = selectedCd,
                            tint = colors.label.neutral,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                onClick = {
                    onSelect(option.value)
                    onDismiss()
                },
            )
        }
    }
}

@Composable
fun EstimatePickerChip(
    minutes: Int?,
    reflectValue: Boolean,
    onSelect: (Int?) -> Unit,
) {
    val colors = UntangleTheme.colors
    val clock = UntangleIcons.Time
    var open by remember { mutableStateOf(false) }
    Box {
        if (reflectValue && minutes != null) {
            AttributeChip(
                label = estimateLabel(minutes),
                icon = clock,
                onClick = { open = !open },
                background = colors.background.gray,
                contentColor = colors.label.neutral,
                textStyle = UntangleTheme.typography.label1,
            )
        } else {
            AttributeChip(
                label = stringResource(R.string.ui_estimate_chip_label),
                icon = clock,
                onClick = { open = !open },
                background = colors.background.basic,
                contentColor = colors.label.alternative,
                textStyle = UntangleTheme.typography.label2,
                borderColor = colors.line.light,
            )
        }
        AttributeDropdownMenu(
            expanded = open,
            options = listOf(PickerOption<Int?>(null, stringResource(R.string.ui_estimate_option_none), clock)) +
                ESTIMATE_PRESETS.map { m -> PickerOption<Int?>(m, estimateLabel(m), clock) },
            selected = minutes,
            onSelect = onSelect,
            onDismiss = { open = false },
        )
    }
}

/** 정합 정본: Figma [Component] Btn/Memo `196:16119`. */
@Composable
fun MemoToggleChip(
    hasMemo: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    if (hasMemo) {
        AttributeChip(
            label = stringResource(R.string.ui_memo_chip_label),
            icon = UntangleIcons.Memo,
            onClick = onClick,
            modifier = modifier,
            background = colors.background.gray,
            contentColor = colors.label.neutral,
            textStyle = UntangleTheme.typography.label1,
        )
    } else {
        AttributeChip(
            label = stringResource(R.string.ui_memo_chip_label),
            icon = UntangleIcons.Memo,
            onClick = onClick,
            modifier = modifier,
            background = colors.background.basic,
            contentColor = colors.label.alternative,
            textStyle = UntangleTheme.typography.label2,
            borderColor = colors.line.light,
        )
    }
}

/** 정합 정본: Figma [Component] Btn/Alarm `732:12432` state=Active. */
@Composable
fun ReminderToggleChip(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    if (enabled) {
        AttributeChip(
            label = stringResource(R.string.ui_reminder_chip_label),
            icon = UntangleIcons.Alarm,
            onClick = onClick,
            modifier = modifier,
            background = colors.background.gray,
            contentColor = colors.label.neutral,
            textStyle = UntangleTheme.typography.label1,
        )
    } else {
        AttributeChip(
            label = stringResource(R.string.ui_reminder_chip_label),
            icon = UntangleIcons.Alarm,
            onClick = onClick,
            modifier = modifier,
            background = colors.background.basic,
            contentColor = colors.label.alternative,
            textStyle = UntangleTheme.typography.label2,
            borderColor = colors.line.light,
        )
    }
}

/**
 * 정합 정본: Figma [Component] Btn/Alarm `732:12432` state=Time.
 * 알림을 끄는 결정은 `ReminderToggleChip` 소관이라 값 없음 상태가 없다 — 이 칩은 켜짐만 그린다.
 *
 * @param isPast 이미 지난 시각. 예약할 것이 없어 저장 경로가 거부하는 값이라 흐리게 그린다.
 */
@Composable
fun ReminderTimeChip(
    time: LocalTime,
    isPast: Boolean,
    onSelect: (LocalTime) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    var open by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        AttributeChip(
            label = reminderLabel(time),
            icon = UntangleIcons.Alarm,
            onClick = { open = !open },
            background = colors.background.gray,
            contentColor = if (isPast) colors.label.assistive else colors.label.neutral,
            textStyle = UntangleTheme.typography.label1,
        )
        if (open) {
            ReminderWheelPopup(
                time = time,
                onSelect = onSelect,
                onDismissRequest = { open = false },
            )
        }
    }
}

@Composable
fun estimateLabel(minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours > 0 && rest == 30 -> stringResource(R.string.ui_duration_hours_half, hours)
        hours > 0 && rest > 0 -> stringResource(R.string.ui_duration_hours_minutes, hours, rest)
        hours > 0 -> stringResource(R.string.ui_duration_hours, hours)
        else -> stringResource(R.string.ui_duration_minutes, minutes)
    }
}

/** 12시간제 시 숫자 — 0시·12시가 둘 다 "12시"라 나머지 연산만으로는 나오지 않는다. */
fun clockHour12(time: LocalTime): Int = (time.hour % 12).let { if (it == 0) 12 else it }

fun isAfternoon(time: LocalTime): Boolean = time.hour >= 12

/** 알림 시각 표기의 정본 — 소비처는 이 함수를 부를 뿐 자체 포맷을 두지 않는다. */
@Composable
fun reminderLabel(time: LocalTime): String = stringResource(
    if (isAfternoon(time)) R.string.ui_reminder_time_pm else R.string.ui_reminder_time_am,
    clockHour12(time),
    time.minute,
)

val ESTIMATE_PRESETS: List<Int> = listOf(5, 10, 15, 30, 45, 60, 90, 120)


@Preview(showBackground = true)
@Composable
private fun AttributePickerChipsPreview() {
    UntangleTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EstimatePickerChip(minutes = null, reflectValue = true, onSelect = {})
                EstimatePickerChip(minutes = 30, reflectValue = true, onSelect = {})
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MemoToggleChip(hasMemo = false, onClick = {})
                MemoToggleChip(hasMemo = true, onClick = {})
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReminderToggleChip(enabled = false, onClick = {})
                ReminderToggleChip(enabled = true, onClick = {})
                ReminderTimeChip(time = LocalTime.of(19, 0), isPast = false, onSelect = {})
                ReminderTimeChip(time = LocalTime.of(7, 0), isPast = true, onSelect = {})
            }
        }
    }
}
