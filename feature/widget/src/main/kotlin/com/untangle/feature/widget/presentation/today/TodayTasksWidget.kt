package com.untangle.feature.widget.presentation.today

import com.untangle.core.deeplink.Source
import com.untangle.feature.widget.R
import com.untangle.feature.widget.WidgetKind
import com.untangle.feature.widget.data.di.WidgetEntryPoint
import com.untangle.feature.widget.data.repository.WidgetTasksRepository
import com.untangle.feature.widget.presentation.TaskListWidget
import com.untangle.feature.widget.presentation.TaskListWidgetSpec

/** 머리·빈 상태·여백은 계획 탭의 오늘, `+` 는 오늘 추가 시트, 행 제목은 그 할 일을 연다. */
internal class TodayTasksWidget : TaskListWidget(WidgetKind.Today) {

    override fun WidgetTasksRepository.observeRows() = observe()

    override suspend fun WidgetTasksRepository.loadRows() = load()

    override suspend fun WidgetTasksRepository.complete(id: String) = markDone(id)

    override fun spec(entryPoint: WidgetEntryPoint): TaskListWidgetSpec {
        val links = entryPoint.planLinks()
        return TaskListWidgetSpec(
            title = R.string.widget_header_title,
            home = { links.today(Source.Widget(it, WidgetKind.Today.wire)) },
            add = { links.add(Source.Widget(it, WidgetKind.Today.wire)) },
            row = { task, count ->
                links.task(task.id, isSample = task.isSample, source = Source.Widget(count, WidgetKind.Today.wire))
            },
        )
    }
}
