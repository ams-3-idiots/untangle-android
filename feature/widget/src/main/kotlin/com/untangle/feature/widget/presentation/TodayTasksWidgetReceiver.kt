package com.untangle.feature.widget.presentation

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.untangle.feature.widget.data.di.widgetEntryPoint

internal class TodayTasksWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = TodayTasksWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val pending = goAsync()
        context.widgetEntryPoint().widgetPresence().syncAsync(onDone = pending::finish)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val entryPoint = context.widgetEntryPoint()
        entryPoint.widgetUpdates().onFirstAttached()
        val pending = goAsync()
        entryPoint.widgetPresence().reportFirstAttachedAsync(onDone = pending::finish)
    }

    /**
     * 마지막 하나가 떨어질 때도 [onDisabled] 앞에 먼저 불린다 — 보유 수가 줄어드는 순간은 여기
     * 하나라, 2에서 1로 줄어드는 경우도 같은 자리에서 잡힌다.
     */
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val pending = goAsync()
        context.widgetEntryPoint().widgetPresence().reportDetachedAsync {
            pending?.finish()
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.widgetEntryPoint().widgetUpdates().onLastDetached()
    }
}
