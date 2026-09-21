package com.untangle.feature.widget.presentation

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.untangle.feature.widget.data.di.widgetEntryPoint

internal val CheckedTaskIdKey = ActionParameters.Key<String>("widget_checked_task_id")

internal class CheckTaskAction : ActionCallback {

    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val taskId = parameters[CheckedTaskIdKey] ?: return
        val entryPoint = context.widgetEntryPoint()
        entryPoint.widgetTasks().markDone(taskId)
        // 무효 전이도 갱신해 런처의 낡은 화면을 따라잡고, 콜드 프로세스에서는 관찰자를 기다리지 않는다.
        TodayTasksWidget().update(context, glanceId)
    }
}
