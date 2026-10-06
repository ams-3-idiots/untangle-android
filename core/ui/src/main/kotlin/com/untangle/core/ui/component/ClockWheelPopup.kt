package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.untangle.core.designsystem.component.UntangleWheelItemHeight
import com.untangle.core.designsystem.component.UntangleWheelPicker
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R
import java.time.LocalTime
import kotlin.math.abs

private val WHEEL_COLUMN_WIDTH = 80.dp
internal val WHEEL_POPUP_HEIGHT = 224.dp
internal val WHEEL_POPUP_PADDING = 20.dp

private val HOUR_OPTIONS: List<Int> = (1..12).toList()

/**
 * 오전/오후·시·분 세 열의 시각 앵커 팝업. 정본 732:530.
 *
 * `DropdownMenu` 안에서 고정 크기로 감싼다 — 무제한 높이 측정이 휠의 `BoxWithConstraints`를
 * 폴백시키고, `LazyColumn`은 intrinsic 측정을 지원하지 않는다.
 * 눈금 밖의 [time] 분은 가장 가까운 눈금으로 붙인다 — 휠은 목록에 없는 값이면 첫 항목으로 튄다.
 * [onSelect]는 휠을 돌려 멈췄을 때만 부르므로, 붙인 눈금은 돌리기 전까지 값으로 나가지 않는다.
 */
@Composable
fun ClockWheelPopup(
    time: LocalTime,
    onSelect: (LocalTime) -> Unit,
    onDismissRequest: () -> Unit,
    minuteStep: Int = 1,
) {
    require(minuteStep > 0 && 60 % minuteStep == 0) { "minuteStep must divide 60: $minuteStep" }
    val minuteOptions = remember(minuteStep) { (0 until 60 step minuteStep).toList() }
    val isPm = isAfternoon(time)
    val selectedHour = clockHour12(time)
    val selectedMinute = minuteOptions.minBy { abs(it - time.minute) }

    fun emit(pm: Boolean, hour: Int, minute: Int) {
        val hour24 = when {
            pm && hour != 12 -> hour + 12
            !pm && hour == 12 -> 0
            else -> hour
        }
        onSelect(LocalTime.of(hour24, minute))
    }

    DropdownMenu(
        expanded = true,
        onDismissRequest = onDismissRequest,
        shape = UntangleTheme.shapes.card,
        containerColor = UntangleTheme.colors.background.basic,
        tonalElevation = 0.dp,
        // 포커스를 가져가면 IME가 내려간다 — 입력 도중 열어도 키보드가 유지돼야 한다.
        properties = PopupProperties(focusable = false),
    ) {
        Box(contentAlignment = Alignment.Center) {
            // 띠는 세 열에 걸쳐 하나다 — 열마다 그리면 가운데가 갈라져 보인다.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .wrapContentHeight()
                    .padding(horizontal = WHEEL_POPUP_PADDING / 2)
                    .height(UntangleWheelItemHeight)
                    .clip(UntangleTheme.shapes.pill)
                    .background(UntangleTheme.colors.background.gray),
            )
            Row(modifier = Modifier.padding(horizontal = WHEEL_POPUP_PADDING)) {
                WheelColumn(
                    width = WHEEL_COLUMN_WIDTH,
                    items = listOf(false, true),
                    selected = isPm,
                    onSelect = { emit(it, selectedHour, selectedMinute) },
                    label = { stringResource(if (it) R.string.ui_wheel_meridiem_pm else R.string.ui_wheel_meridiem_am) },
                )
                WheelColumn(
                    width = WHEEL_COLUMN_WIDTH,
                    items = HOUR_OPTIONS,
                    selected = selectedHour,
                    onSelect = { emit(isPm, it, selectedMinute) },
                    label = { stringResource(R.string.ui_wheel_hour_number, it) },
                )
                WheelColumn(
                    width = WHEEL_COLUMN_WIDTH,
                    items = minuteOptions,
                    selected = selectedMinute,
                    onSelect = { emit(isPm, selectedHour, it) },
                    label = { stringResource(R.string.ui_wheel_minute_two_digit, it) },
                )
            }
        }
    }
}

/** 12시간제 시 숫자 — 0시·12시가 둘 다 "12시"라 나머지 연산만으로는 나오지 않는다. */
fun clockHour12(time: LocalTime): Int = (time.hour % 12).let { if (it == 0) 12 else it }

fun isAfternoon(time: LocalTime): Boolean = time.hour >= 12

@Composable
fun clockLabel(time: LocalTime): String = stringResource(
    if (isAfternoon(time)) R.string.ui_time_pm else R.string.ui_time_am,
    clockHour12(time),
    time.minute,
)

@Composable
internal fun <T> WheelColumn(
    width: Dp,
    items: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
) {
    UntangleWheelPicker(
        items = items,
        selected = selected,
        onSelect = onSelect,
        modifier = Modifier.width(width).height(WHEEL_POPUP_HEIGHT),
        showHighlight = false,
    ) { item, isSelected ->
        Text(
            text = label(item),
            style = if (isSelected) UntangleTheme.typography.subtitle1 else UntangleTheme.typography.body2,
            color = if (isSelected) UntangleTheme.colors.label.strong else UntangleTheme.colors.label.alternative,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ClockWheelPopupPreview() {
    UntangleTheme {
        Surface(
            modifier = Modifier.width(WHEEL_COLUMN_WIDTH * 3 + WHEEL_POPUP_PADDING * 2).height(WHEEL_POPUP_HEIGHT),
            shape = UntangleTheme.shapes.card,
            color = UntangleTheme.colors.background.basic,
            shadowElevation = UntangleTheme.dimens.popElevation,
        ) {
            Row(modifier = Modifier.padding(horizontal = WHEEL_POPUP_PADDING)) {
                WheelColumn(
                    width = WHEEL_COLUMN_WIDTH,
                    items = listOf(false, true),
                    selected = true,
                    onSelect = {},
                    label = { stringResource(if (it) R.string.ui_wheel_meridiem_pm else R.string.ui_wheel_meridiem_am) },
                )
                WheelColumn(
                    width = WHEEL_COLUMN_WIDTH,
                    items = HOUR_OPTIONS,
                    selected = 7,
                    onSelect = {},
                    label = { stringResource(R.string.ui_wheel_hour_number, it) },
                )
                WheelColumn(
                    width = WHEEL_COLUMN_WIDTH,
                    items = (0 until 60 step 5).toList(),
                    selected = 0,
                    onSelect = {},
                    label = { stringResource(R.string.ui_wheel_minute_two_digit, it) },
                )
            }
        }
    }
}
