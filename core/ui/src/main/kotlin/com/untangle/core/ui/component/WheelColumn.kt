package com.untangle.core.ui.component

import android.content.Context
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleWheelPicker
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R
import java.time.LocalTime

internal val WHEEL_POPUP_HEIGHT = 224.dp
internal val WHEEL_POPUP_PADDING = 20.dp

/** 12시간제 시 숫자 — 0시·12시가 둘 다 "12시"라 나머지 연산만으로는 나오지 않는다. */
fun clockHour12(time: LocalTime): Int = (time.hour % 12).let { if (it == 0) 12 else it }

fun isAfternoon(time: LocalTime): Boolean = time.hour >= 12

@Composable
fun clockLabel(time: LocalTime): String = stringResource(clockLabelRes(time), clockHour12(time), time.minute)

fun Context.clockLabel(time: LocalTime): String = getString(clockLabelRes(time), clockHour12(time), time.minute)

private fun clockLabelRes(time: LocalTime): Int = if (isAfternoon(time)) R.string.ui_time_pm else R.string.ui_time_am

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
