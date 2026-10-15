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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleWheelItemHeight
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R
import kotlin.math.abs

private val DURATION_COLUMN_WIDTH = 104.dp

/**
 * 시간(0..[maxHours])·분([minuteStep]분 단위) 두 열의 길이 앵커 팝업. 0시간에서는 [minMinutes]보다 짧은 분을 목록에서 빼고,
 * 시간 열을 0으로 돌려 합계가 그보다 작아지면 [minMinutes]로 올린다.
 *
 * `DropdownMenu` 안에서 고정 크기로 감싼다 — 메뉴 `Column`의 intrinsic 측정을 `LazyColumn`이
 * 지원하지 않고, 무제한 높이 측정이 휠의 `BoxWithConstraints`를 폴백시킨다.
 * 눈금 밖의 [minutes] 분은 가장 가까운 눈금으로 붙인다 — 휠은 목록에 없는 값이면 첫 항목으로 튄다.
 * [onSelect]는 휠을 돌려 멈췄을 때만 부르므로, 붙인 눈금은 돌리기 전까지 값으로 나가지 않는다.
 */
@Composable
fun DurationWheelPopup(
    minutes: Int?,
    maxHours: Int,
    minMinutes: Int,
    onSelect: (Int) -> Unit,
    onDismissRequest: () -> Unit,
    minuteStep: Int = 5,
    horizontalPadding: Dp = UntangleTheme.dimens.space4,
) {
    require(minuteStep > 0 && 60 % minuteStep == 0) { "minuteStep must divide 60: $minuteStep" }
    val hourOptions = remember(maxHours) { (0..maxHours).toList() }
    val total = minutes ?: 0
    val selectedHour = (total / 60).coerceIn(0, maxHours)
    val isZeroHour = selectedHour == 0
    val minuteOptions = remember(minuteStep, minMinutes, isZeroHour) {
        (0 until 60 step minuteStep).filter { !isZeroHour || it >= minMinutes }
    }
    val selectedMinute = minuteOptions.minBy { abs(it - total % 60) }

    fun emit(hour: Int, minute: Int) = onSelect(maxOf(hour * 60 + minute, minMinutes))

    DropdownMenu(
        expanded = true,
        onDismissRequest = onDismissRequest,
        shape = UntangleTheme.shapes.card,
        containerColor = UntangleTheme.colors.background.basic,
        tonalElevation = 0.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            // 띠는 두 열에 걸쳐 하나다 — 열마다 그리면 가운데가 갈라져 보인다.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .wrapContentHeight()
                    .padding(horizontal = UntangleTheme.dimens.space2)
                    .height(UntangleWheelItemHeight)
                    .clip(UntangleTheme.shapes.md)
                    .background(UntangleTheme.colors.background.gray),
            )
            Row(modifier = Modifier.padding(horizontal = horizontalPadding)) {
                WheelColumn(
                    width = DURATION_COLUMN_WIDTH,
                    items = hourOptions,
                    selected = selectedHour,
                    onSelect = { emit(it, selectedMinute) },
                    label = { stringResource(R.string.ui_wheel_hours, it) },
                )
                WheelColumn(
                    width = DURATION_COLUMN_WIDTH,
                    items = minuteOptions,
                    selected = selectedMinute,
                    onSelect = { emit(selectedHour, it) },
                    label = { stringResource(R.string.ui_wheel_minutes, it) },
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DurationWheelPopupPreview() {
    UntangleTheme {
        Surface(
            modifier = Modifier.width(DURATION_COLUMN_WIDTH * 2).height(WHEEL_POPUP_HEIGHT),
            shape = UntangleTheme.shapes.card,
            color = UntangleTheme.colors.background.basic,
            shadowElevation = UntangleTheme.dimens.popElevation,
        ) {
            Row {
                WheelColumn(
                    width = DURATION_COLUMN_WIDTH,
                    items = (0..12).toList(),
                    selected = 1,
                    onSelect = {},
                    label = { stringResource(R.string.ui_wheel_hours, it) },
                )
                WheelColumn(
                    width = DURATION_COLUMN_WIDTH,
                    items = (0 until 60 step 5).toList(),
                    selected = 30,
                    onSelect = {},
                    label = { stringResource(R.string.ui_wheel_minutes, it) },
                )
            }
        }
    }
}
