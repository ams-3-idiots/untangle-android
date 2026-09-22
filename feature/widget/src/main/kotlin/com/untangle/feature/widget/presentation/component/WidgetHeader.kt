package com.untangle.feature.widget.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.untangle.feature.widget.R
import com.untangle.feature.widget.presentation.WidgetColors
import com.untangle.feature.widget.presentation.WidgetLayout

/**
 * 남은 개수가 0 이면 숫자를 빼고 제목만 남긴다 — 0 으로 적으면 "할 일이 없음"과 "숫자가 0인
 * 목록"이 같은 화면에 함께 있게 된다.
 */
@Composable
internal fun WidgetHeader(layout: WidgetLayout, remainingCount: Int) {
    val context = LocalContext.current
    val compact = layout == WidgetLayout.Compact
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = context.getString(R.string.widget_header_title),
            style = TextStyle(
                color = WidgetColors.accent,
                fontSize = if (compact) 15.sp else 17.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
        if (remainingCount > 0) {
            Spacer(GlanceModifier.width(if (compact) 4.dp else 5.dp))
            Text(
                text = remainingCount.toString(),
                style = TextStyle(
                    color = WidgetColors.secondary,
                    fontSize = if (compact) 12.sp else 13.sp,
                ),
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        WidgetAddButton(compact)
    }
}
