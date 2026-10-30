package com.untangle.feature.widget.presentation.todayplan

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import com.untangle.feature.widget.domain.model.WidgetKind
import com.untangle.feature.widget.data.di.widgetEntryPoint
import com.untangle.feature.widget.presentation.util.TASK_LIST_PREVIEW_SIZE_MODE
import com.untangle.feature.widget.presentation.util.WidgetCheckAnimationState
import com.untangle.feature.widget.presentation.util.checkWidgetTask
import com.untangle.feature.widget.presentation.util.previewTasks
import java.time.LocalDate

internal class TodayPlanWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override val previewSizeMode = TASK_LIST_PREVIEW_SIZE_MODE

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val planLinks = context.widgetEntryPoint().planLinks()
        val tasks = previewTasks(context, timed = true)
        provideContent { TodayPlanWidgetContent(LocalDate.now(), tasks, emptyMap(), planLinks) { _, _ -> } }
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = context.widgetEntryPoint()
        val repository = entryPoint.widgetTasks()
        val planLinks = entryPoint.planLinks()
        val timeline = entryPoint.todayPlanTimeline()
        val initial = timeline.load()
        provideContent {
            val todayPlan = remember { timeline.observe() }
            val current by todayPlan.collectAsState(initial)
            val checkAnimation = remember { WidgetCheckAnimationState() }
            val actionScope = rememberCoroutineScope()
            TodayPlanWidgetContent(
                day = current.day,
                tasks = checkAnimation.mergeWith(current.tasks),
                checkFrames = checkAnimation.frames,
                planLinks = planLinks,
                onCheckTask = { task, index ->
                    actionScope.checkWidgetTask(entryPoint, checkAnimation, task, index, WidgetKind.TodayPlan) {
                        repository.markDayPlanTaskDone(it, timeline.today())
                    }
                },
            )
        }
    }
}

internal class TodayPlanWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = TodayPlanWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        context.widgetEntryPoint().widgetUpdates().onFirstAttached(WidgetKind.TodayPlan)
    }

    /** 놓을 때·재부팅 뒤·앱 갱신 뒤에 불린다 — 재부팅은 걸어 둔 알람을 지운다. */
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        context.widgetEntryPoint().widgetUpdates().onTodayPlanWidgetsChanged()
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        context.widgetEntryPoint().widgetUpdates().onDetached(WidgetKind.TodayPlan)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        val updates = context.widgetEntryPoint().widgetUpdates()
        updates.onLastDetached(WidgetKind.TodayPlan)
        updates.onTodayPlanWidgetsChanged()
    }
}
