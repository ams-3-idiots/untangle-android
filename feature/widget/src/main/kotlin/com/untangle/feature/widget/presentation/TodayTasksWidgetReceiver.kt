package com.untangle.feature.widget.presentation

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.untangle.feature.widget.WidgetKind
import com.untangle.feature.widget.data.di.widgetEntryPoint
import com.untangle.feature.widget.presentation.today.TodayTasksWidget

internal class TodayTasksWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = TodayTasksWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        context.widgetEntryPoint().widgetUpdates().onFirstAttached(WidgetKind.Today)
    }

    /** 보유 수가 줄어드는 순간은 여기 하나라, 2에서 1로 줄어드는 경우도 같은 자리에서 잡힌다. */
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        context.widgetEntryPoint().widgetUpdates().onDetached(WidgetKind.Today)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.widgetEntryPoint().widgetUpdates().onLastDetached(WidgetKind.Today)
    }
}
