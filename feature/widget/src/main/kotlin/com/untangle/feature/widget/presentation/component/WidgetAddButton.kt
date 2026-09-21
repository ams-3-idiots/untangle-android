package com.untangle.feature.widget.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.size
import com.untangle.core.designsystem.R as DesignSystemR
import com.untangle.feature.widget.R
import com.untangle.feature.widget.presentation.WidgetColors
import com.untangle.feature.widget.presentation.openApp
import com.untangle.feature.widget.widgetAddUri

/** `+` 는 기본 상태와 빈 상태 모두에 둔다 — 할 일이 없을 때야말로 추가 진입이 필요하다. */
@Composable
internal fun WidgetAddButton(compact: Boolean) {
    val diameter = if (compact) 28.dp else 32.dp
    Box(
        modifier = GlanceModifier
            .size(diameter)
            .background(WidgetColors.accent)
            .cornerRadius(diameter / 2)
            .clickable(openApp(widgetAddUri())),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(DesignSystemR.drawable.ic_untangle_plus),
            contentDescription = LocalContext.current.getString(R.string.widget_cd_add),
            colorFilter = ColorFilter.tint(WidgetColors.onAccent),
            modifier = GlanceModifier.size(if (compact) 15.dp else 17.dp),
        )
    }
}
