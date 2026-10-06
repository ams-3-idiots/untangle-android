package com.untangle.feature.plan.presentation.component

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
import com.untangle.feature.plan.R
import java.time.DayOfWeek

private val DayCircleSize = 36.dp

// 타이포그래피 토큰에 17 슬롯이 없어 subtitle2(행간 21)의 글자 크기만 키운다.
private val DayNumberFontSize = 17.sp

/** 호출자가 [modifier]로 칸 크기를 주면 그 칸 전체가 누르는 영역이고, 주지 않으면 36dp 원이 영역이다. */
@Composable
internal fun DayCircle(
    day: Int,
    selected: Boolean,
    isToday: Boolean,
    isPast: Boolean,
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
        DayNumber(day = day, selected = selected, isToday = isToday, isPast = isPast)
    }
}

@Composable
internal fun DayNumber(
    day: Int,
    selected: Boolean,
    isToday: Boolean,
    isPast: Boolean,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val colors = UntangleTheme.colors
    val numberColor = when {
        selected -> colors.staticWhite
        isToday -> colors.primary.strong
        isPast -> colors.label.alternative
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
internal fun DayOfWeek.labelRes(): Int = when (this) {
    DayOfWeek.MONDAY -> R.string.plan_week_day_mon
    DayOfWeek.TUESDAY -> R.string.plan_week_day_tue
    DayOfWeek.WEDNESDAY -> R.string.plan_week_day_wed
    DayOfWeek.THURSDAY -> R.string.plan_week_day_thu
    DayOfWeek.FRIDAY -> R.string.plan_week_day_fri
    DayOfWeek.SATURDAY -> R.string.plan_week_day_sat
    DayOfWeek.SUNDAY -> R.string.plan_week_day_sun
}
