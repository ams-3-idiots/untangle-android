package com.untangle.core.ui.component

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R
import java.time.DayOfWeek

private val DayCircleSize = 36.dp

// 타이포그래피 토큰에 17 슬롯이 없어 subtitle2(행간 21)의 글자 크기만 키운다.
private val DayNumberFontSize = 17.sp

@Composable
internal fun DayCircle(
    day: Int,
    selected: Boolean,
    isToday: Boolean,
    isOutsideMonth: Boolean,
    enabled: Boolean,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .pressScaleClickable(onClick = onClick, enabled = enabled)
            .clearAndSetSemantics {
                contentDescription = description
                this.selected = selected
            },
    ) {
        DayNumber(day = day, selected = selected, isToday = isToday, isOutsideMonth = isOutsideMonth)
    }
}

@Composable
fun DayNumber(
    day: Int,
    selected: Boolean,
    isToday: Boolean,
    isOutsideMonth: Boolean = false,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val colors = UntangleTheme.colors
    // 지난 날은 고를 수 없어도 흐리게 하지 않는다. 흐린 숫자는 달력에서 이번 달이 아닌 날만 뜻한다.
    val numberColor = when {
        selected -> colors.staticWhite
        isToday -> colors.primary.strong
        isOutsideMonth -> colors.label.alternative
        else -> colors.label.strong
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(DayCircleSize)
            .background(if (selected) colors.staticBlack else Color.Transparent, CircleShape),
    ) {
        Text(
            text = day.toString(),
            style = UntangleTheme.typography.subtitle2.copy(fontSize = DayNumberFontSize),
            color = numberColor,
        )
        overlay()
    }
}

@StringRes
fun DayOfWeek.labelRes(): Int = when (this) {
    DayOfWeek.MONDAY -> R.string.ui_week_day_mon
    DayOfWeek.TUESDAY -> R.string.ui_week_day_tue
    DayOfWeek.WEDNESDAY -> R.string.ui_week_day_wed
    DayOfWeek.THURSDAY -> R.string.ui_week_day_thu
    DayOfWeek.FRIDAY -> R.string.ui_week_day_fri
    DayOfWeek.SATURDAY -> R.string.ui_week_day_sat
    DayOfWeek.SUNDAY -> R.string.ui_week_day_sun
}
