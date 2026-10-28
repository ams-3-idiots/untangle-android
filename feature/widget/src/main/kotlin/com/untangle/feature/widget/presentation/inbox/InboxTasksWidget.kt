package com.untangle.feature.widget.presentation.inbox

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.untangle.core.deeplink.Source
import com.untangle.feature.widget.R
import com.untangle.feature.widget.WidgetKind
import com.untangle.feature.widget.data.di.WidgetEntryPoint
import com.untangle.feature.widget.data.di.widgetEntryPoint
import com.untangle.feature.widget.data.repository.WidgetTasksRepository
import com.untangle.feature.widget.presentation.TaskListWidget
import com.untangle.feature.widget.presentation.TaskListWidgetSpec

/**
 * 날짜 없는 할 일(보관함). `+` 는 할 일 탭 추가 시트, 나머지 자리는 모두 할 일 탭을 연다 — 행 제목도
 * 그 할 일의 수정 화면이 아니라 탭이고, 계획 탭에는 날짜 없는 할 일이 보이지 않아 그리로 가지 않는다.
 */
internal class InboxTasksWidget : TaskListWidget(WidgetKind.Inbox) {

    override fun WidgetTasksRepository.observeRows() = observeInbox()

    override suspend fun WidgetTasksRepository.loadRows() = loadInbox()

    override suspend fun WidgetTasksRepository.complete(id: String) = markInboxTaskDone(id)

    override fun spec(entryPoint: WidgetEntryPoint): TaskListWidgetSpec {
        val links = entryPoint.todoLinks()
        return TaskListWidgetSpec(
            title = R.string.widget_inbox_title,
            home = { links.home(Source.Widget(it, WidgetKind.Inbox.wire)) },
            add = { links.add(Source.Widget(it, WidgetKind.Inbox.wire)) },
            row = { _, count -> links.home(Source.Widget(count, WidgetKind.Inbox.wire)) },
        )
    }
}

internal class InboxTasksWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = InboxTasksWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        context.widgetEntryPoint().widgetUpdates().onFirstAttached(WidgetKind.Inbox)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        context.widgetEntryPoint().widgetUpdates().onDetached(WidgetKind.Inbox)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.widgetEntryPoint().widgetUpdates().onLastDetached(WidgetKind.Inbox)
    }
}
