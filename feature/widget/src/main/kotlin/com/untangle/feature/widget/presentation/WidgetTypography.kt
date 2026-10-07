package com.untangle.feature.widget.presentation

import androidx.compose.ui.unit.sp
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle

internal object WidgetTypography {
    val header = TextStyle(color = WidgetColors.accent, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    val compactCount = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp)
    val wideCount = TextStyle(color = WidgetColors.secondary, fontSize = 14.sp)
    val taskTitle = TextStyle(color = WidgetColors.title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    val taskTime = TextStyle(color = WidgetColors.secondary, fontSize = 14.sp)
    val compactEmptyTitle = TextStyle(
        color = WidgetColors.secondary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
    )
    val wideEmptyTitle = TextStyle(
        color = WidgetColors.title,
        fontSize = 16.sp,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
    )
    val emptyMessage = TextStyle(color = WidgetColors.secondary, fontSize = 14.sp, textAlign = TextAlign.Center)
}
