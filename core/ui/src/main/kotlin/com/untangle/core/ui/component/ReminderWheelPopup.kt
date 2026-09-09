package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

private val COLUMN_WIDTH_MERIDIEM = 96.dp
private val COLUMN_WIDTH_HOUR = 88.dp
private val COLUMN_WIDTH_MINUTE = 96.dp
private val WHEEL_POPUP_WIDTH = COLUMN_WIDTH_MERIDIEM + COLUMN_WIDTH_HOUR + COLUMN_WIDTH_MINUTE
private val WHEEL_POPUP_HEIGHT = 272.dp

private val HOUR_OPTIONS: List<Int> = (1..12).toList()
/** 5분 눈금 12칸 — 알림 시각은 분 단위 정밀도가 필요 없다. */
private val MINUTE_OPTIONS: List<Int> = (0..55 step 5).toList()

/**
 * 알림 시각 앵커 팝업 — 오전/오후·시·분(5분 단위) 세 열의 휠. 정본 732:530.
 *
 * `EstimateWheelPopup`과 같은 이유로 `DropdownMenu` 안에서 고정 크기로 감싼다 — 무제한
 * 높이 측정이 휠의 `BoxWithConstraints`를 폴백시키고, `LazyColumn`은 intrinsic 측정을
 * 지원하지 않는다. 알림을 끄는 결정은 이 팝업 밖(호출부 토글) 소관이라 값 없음 상태는
 * 여기서 표현하지 않는다.
 */
@Composable
fun ReminderWheelPopup(
    time: LocalTime,
    onSelect: (LocalTime) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val isPm = isAfternoon(time)
    val selectedHour = clockHour12(time)
    // 5분 눈금 밖의 값(다른 경로가 채운 분)이 와도 휠이 첫 항목으로 튀지 않도록 가장
    // 가까운 칸에 붙인다.
    val selectedMinute = MINUTE_OPTIONS.minBy { abs(it - time.minute) }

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
        // 포커스를 가져가면 IME가 내려간다 — 제목 입력 도중 칩을 눌러도 키보드가 유지돼야 한다.
        properties = PopupProperties(focusable = false),
    ) {
        Box(contentAlignment = Alignment.Center) {
            // 띠는 세 열에 걸쳐 하나다 — 열마다 그리면 가운데가 갈라져 보인다.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .wrapContentHeight()
                    .height(UntangleWheelItemHeight)
                    .clip(UntangleTheme.shapes.sm)
                    .background(UntangleTheme.colors.background.gray),
            )
            Row {
                WheelColumn(
                    items = listOf(false, true),
                    selected = isPm,
                    onSelect = { emit(it, selectedHour, selectedMinute) },
                    width = COLUMN_WIDTH_MERIDIEM,
                    label = { stringResource(if (it) R.string.ui_wheel_meridiem_pm else R.string.ui_wheel_meridiem_am) },
                )
                WheelColumn(
                    items = HOUR_OPTIONS,
                    selected = selectedHour,
                    onSelect = { emit(isPm, it, selectedMinute) },
                    width = COLUMN_WIDTH_HOUR,
                    label = { stringResource(R.string.ui_wheel_hour_number, it) },
                )
                WheelColumn(
                    items = MINUTE_OPTIONS,
                    selected = selectedMinute,
                    onSelect = { emit(isPm, selectedHour, it) },
                    width = COLUMN_WIDTH_MINUTE,
                    label = { stringResource(R.string.ui_wheel_minute_two_digit, it) },
                )
            }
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
private fun ReminderWheelPopupPreview() {
    UntangleTheme {
        Surface(
            modifier = Modifier.width(WHEEL_POPUP_WIDTH).height(WHEEL_POPUP_HEIGHT),
            shape = UntangleTheme.shapes.card,
            color = UntangleTheme.colors.background.basic,
            shadowElevation = UntangleTheme.dimens.popElevation,
        ) {
            Row {
                WheelColumn(
                    items = listOf(false, true),
                    selected = true,
                    onSelect = {},
                    width = COLUMN_WIDTH_MERIDIEM,
                    label = { stringResource(if (it) R.string.ui_wheel_meridiem_pm else R.string.ui_wheel_meridiem_am) },
                )
                WheelColumn(
                    items = HOUR_OPTIONS,
                    selected = 7,
                    onSelect = {},
                    width = COLUMN_WIDTH_HOUR,
                    label = { stringResource(R.string.ui_wheel_hour_number, it) },
                )
                WheelColumn(
                    items = MINUTE_OPTIONS,
                    selected = 0,
                    onSelect = {},
                    width = COLUMN_WIDTH_MINUTE,
                    label = { stringResource(R.string.ui_wheel_minute_two_digit, it) },
                )
            }
        }
    }
}
