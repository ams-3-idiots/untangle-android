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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.untangle.core.common.time.clockFields
import com.untangle.core.designsystem.component.UntangleWheelItemHeight
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R
import java.time.LocalTime
import kotlin.math.abs

private val MERIDIEM_COLUMN_WIDTH = 88.dp
private val HOUR_COLUMN_WIDTH = 76.dp
private val MINUTE_COLUMN_WIDTH = 88.dp

private val HOUR_OPTIONS: List<Int> = (1..12).toList()

/**
 * 오전/오후·시·분 세 열의 시각 앵커 팝업. 정본 732:530.
 * 24시간제 여부, 오전/오후 열의 앞뒤, 시 자릿수는 앱 언어의 시각 라벨 패턴을 따른다.
 *
 * `DropdownMenu` 안에서 고정 크기로 감싼다 — 무제한 높이 측정이 휠의 `BoxWithConstraints`를
 * 폴백시키고, `LazyColumn`은 intrinsic 측정을 지원하지 않는다.
 * 눈금 밖의 [time] 분은 가장 가까운 눈금으로 붙인다 — 휠은 목록에 없는 값이면 첫 항목으로 튄다.
 * [onSelect]는 휠을 돌려 멈췄을 때만 부르므로, 붙인 눈금은 돌리기 전까지 값으로 나가지 않는다.
 */
@Composable
internal fun ClockWheelPopup(
    time: LocalTime,
    onSelect: (LocalTime) -> Unit,
    onDismissRequest: () -> Unit,
    minuteStep: Int = 1,
) {
    require(minuteStep > 0 && 60 % minuteStep == 0) { "minuteStep must divide 60: $minuteStep" }
    val minuteOptions = remember(minuteStep) { (0 until 60 step minuteStep).toList() }
    val locale = appLocale()
    val fields = remember(locale) { clockFields(locale) }
    val is24Hour = fields.is24Hour
    val isPm = isAfternoon(time)
    val selectedHour = if (is24Hour) time.hour else clockHour12(time)
    val selectedMinute = minuteOptions.minBy { abs(it - time.minute) }

    fun emit(pm: Boolean, hour: Int, minute: Int) {
        val hour24 = when {
            is24Hour -> hour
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
                    .padding(horizontal = UntangleTheme.dimens.space2)
                    .height(UntangleWheelItemHeight)
                    .clip(UntangleTheme.shapes.md)
                    .background(UntangleTheme.colors.background.gray),
            )
            Row(modifier = Modifier.padding(horizontal = UntangleTheme.dimens.space3)) {
                val meridiem = @Composable {
                    WheelColumn(
                        width = MERIDIEM_COLUMN_WIDTH,
                        items = listOf(false, true),
                        selected = isPm,
                        onSelect = { emit(it, selectedHour, selectedMinute) },
                        label = { stringResource(if (it) R.string.ui_wheel_meridiem_pm else R.string.ui_wheel_meridiem_am) },
                    )
                }
                if (!is24Hour && fields.meridiemFirst) meridiem()
                WheelColumn(
                    width = HOUR_COLUMN_WIDTH,
                    items = if (is24Hour) (0..23).toList() else HOUR_OPTIONS,
                    selected = selectedHour,
                    onSelect = { emit(isPm, it, selectedMinute) },
                    label = {
                        stringResource(if (fields.padsHour) R.string.ui_wheel_two_digit else R.string.ui_wheel_hour_number, it)
                    },
                )
                WheelColumn(
                    width = MINUTE_COLUMN_WIDTH,
                    items = minuteOptions,
                    selected = selectedMinute,
                    onSelect = { emit(isPm, selectedHour, it) },
                    label = { stringResource(R.string.ui_wheel_two_digit, it) },
                )
                if (!is24Hour && !fields.meridiemFirst) meridiem()
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ClockWheelPopupPreview() {
    UntangleTheme {
        Surface(
            modifier = Modifier
                .width(MERIDIEM_COLUMN_WIDTH + HOUR_COLUMN_WIDTH + MINUTE_COLUMN_WIDTH + UntangleTheme.dimens.space3 * 2)
                .height(WHEEL_POPUP_HEIGHT),
            shape = UntangleTheme.shapes.card,
            color = UntangleTheme.colors.background.basic,
            shadowElevation = UntangleTheme.dimens.popElevation,
        ) {
            Row(modifier = Modifier.padding(horizontal = UntangleTheme.dimens.space3)) {
                WheelColumn(
                    width = MERIDIEM_COLUMN_WIDTH,
                    items = listOf(false, true),
                    selected = true,
                    onSelect = {},
                    label = { stringResource(if (it) R.string.ui_wheel_meridiem_pm else R.string.ui_wheel_meridiem_am) },
                )
                WheelColumn(
                    width = HOUR_COLUMN_WIDTH,
                    items = HOUR_OPTIONS,
                    selected = 7,
                    onSelect = {},
                    label = { stringResource(R.string.ui_wheel_hour_number, it) },
                )
                WheelColumn(
                    width = MINUTE_COLUMN_WIDTH,
                    items = (0 until 60 step 5).toList(),
                    selected = 0,
                    onSelect = {},
                    label = { stringResource(R.string.ui_wheel_two_digit, it) },
                )
            }
        }
    }
}
