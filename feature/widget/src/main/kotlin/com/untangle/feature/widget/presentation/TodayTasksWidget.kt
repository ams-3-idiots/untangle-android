package com.untangle.feature.widget.presentation

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import com.untangle.feature.widget.data.di.widgetEntryPoint
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.presentation.component.WidgetEmptyList
import com.untangle.feature.widget.presentation.component.WidgetHeader
import com.untangle.feature.widget.presentation.component.WidgetTaskList

private val WIDGET_CORNER_RADIUS = 28.dp

internal class TodayTasksWidget : GlanceAppWidget() {

    /**
     * 등재한 크기 중 하나를 고르게 하지 않고 런처가 준 크기를 그대로 받는다 — 등재한 크기만 보고
     * 줄 수를 정하면 세로로 키운 위젯이 여전히 시안과 같은 줄 수로 그려진다.
     */
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repository = context.widgetEntryPoint().widgetTasks()
        // 세션이 사는 동안 이 함수는 다시 불리지 않는다 — 바깥에서 한 번 읽어 두면 그 값이 세션
        // 수명 내내 얼어붙어 갱신이 화면에 닿지 않는다. 그래서 컴포지션이 직접 관찰하고, 첫
        // 프레임만 여기서 읽어 빈 상태가 깜빡이지 않게 한다.
        val initial = repository.load()
        provideContent {
            val tasks by repository.observe().collectAsState(initial)
            TodayTasksWidgetContent(tasks)
        }
    }
}

@Composable
private fun TodayTasksWidgetContent(tasks: List<WidgetTask>) {
    val size = LocalSize.current
    val layout = widgetLayoutFor(size.width)
    // 글자 크기가 `sp` 라 행 높이가 사용자의 글꼴 배율을 탄다.
    val metrics = WidgetMetrics.of(layout, LocalContext.current.resources.configuration.fontScale)
    val listHeight = metrics.listHeight(size.height)

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(WidgetColors.surface)
            .cornerRadius(WIDGET_CORNER_RADIUS)
            .padding(metrics.padding),
    ) {
        WidgetHeader(layout = layout, remainingCount = tasks.size)
        Spacer(GlanceModifier.height(metrics.headerGap))
        if (tasks.isEmpty()) {
            WidgetEmptyList(layout = layout, metrics = metrics, listHeight = listHeight)
        } else {
            WidgetTaskList(
                layout = layout,
                metrics = metrics,
                rows = tasks,
                listHeight = listHeight,
            )
        }
    }
}
