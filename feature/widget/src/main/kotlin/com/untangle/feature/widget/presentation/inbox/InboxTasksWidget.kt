package com.untangle.feature.widget.presentation.inbox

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
import com.untangle.core.deeplink.Source
import com.untangle.feature.widget.domain.model.WidgetKind
import com.untangle.feature.widget.data.di.WidgetEntryPoint
import com.untangle.feature.widget.data.di.widgetEntryPoint
import com.untangle.feature.widget.presentation.inbox.component.InboxWidgetContent
import com.untangle.feature.widget.presentation.inbox.component.InboxWidgetLinks
import com.untangle.feature.widget.presentation.util.TASK_LIST_PREVIEW_SIZE_MODE
import com.untangle.feature.widget.presentation.util.WidgetCheckAnimationState
import com.untangle.feature.widget.presentation.util.checkWidgetTask
import com.untangle.feature.widget.presentation.util.previewTasks

/**
 * 날짜 없는 할 일(보관함). `+` 는 할 일 탭 추가 시트, 나머지 자리는 모두 할 일 탭을 연다 — 행 제목도
 * 그 할 일의 수정 화면이 아니라 탭이고, 계획 탭에는 날짜 없는 할 일이 보이지 않아 그리로 가지 않는다.
 */
internal class InboxTasksWidget : GlanceAppWidget() {

    /** 가로 리사이즈 중 실제 폭을 받아 2×2와 4×2 배치를 고른다. */
    override val sizeMode: SizeMode = SizeMode.Exact

    override val previewSizeMode = TASK_LIST_PREVIEW_SIZE_MODE

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val links = inboxLinks(context.widgetEntryPoint())
        val tasks = previewTasks(context, timed = false)
        provideContent { InboxWidgetContent(tasks, emptyMap(), links) { _, _ -> } }
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = context.widgetEntryPoint()
        val repository = entryPoint.widgetTasks()
        val links = inboxLinks(entryPoint)
        // 세션이 사는 동안 이 함수는 다시 불리지 않는다 — 바깥에서 한 번 읽어 두면 그 값이 세션
        // 수명 내내 얼어붙어 갱신이 화면에 닿지 않는다. 그래서 컴포지션이 직접 관찰하고, 첫
        // 프레임만 여기서 읽어 빈 상태가 깜빡이지 않게 한다.
        val initial = repository.loadInbox()
        provideContent {
            val tasks by repository.observeInbox().collectAsState(initial)
            val checkAnimation = remember { WidgetCheckAnimationState() }
            val actionScope = rememberCoroutineScope()
            InboxWidgetContent(
                tasks = checkAnimation.mergeWith(tasks),
                checkFrames = checkAnimation.frames,
                links = links,
                onCheckTask = { task, index ->
                    actionScope.checkWidgetTask(entryPoint, checkAnimation, task, index, WidgetKind.Inbox) {
                        repository.markInboxTaskDone(it)
                    }
                },
            )
        }
    }

    private fun inboxLinks(entryPoint: WidgetEntryPoint): InboxWidgetLinks {
        val links = entryPoint.todoLinks()
        return InboxWidgetLinks(
            inbox = { links.inbox(Source.Widget(it, WidgetKind.Inbox.wire)) },
            add = { links.add(Source.Widget(it, WidgetKind.Inbox.wire)) },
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
