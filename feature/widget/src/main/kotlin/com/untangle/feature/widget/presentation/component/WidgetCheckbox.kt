package com.untangle.feature.widget.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.layout.size
import com.untangle.feature.widget.R
import com.untangle.feature.widget.presentation.WidgetColors

/** 라벨이 제목을 받는다 — 어느 할 일을 완료하는 것인지가 읽혀야 한다. */
@Composable
internal fun WidgetCheckbox(title: String, size: Dp) {
    Image(
        provider = ImageProvider(R.drawable.ic_widget_checkbox),
        contentDescription = LocalContext.current.getString(R.string.widget_cd_check, title),
        colorFilter = ColorFilter.tint(WidgetColors.checkbox),
        modifier = GlanceModifier.size(size),
    )
}
