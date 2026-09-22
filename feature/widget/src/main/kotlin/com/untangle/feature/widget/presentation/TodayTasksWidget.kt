package com.untangle.feature.widget.presentation

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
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
import com.untangle.feature.widget.widgetHomeUri
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val WIDGET_CORNER_RADIUS = 28.dp

/** 로그인 게이트를 한 Activity에 유지하고 feature → app 의존 없이 정규화된 이름으로 연다. */
private const val MAIN_ACTIVITY = "com.untangle.app.MainActivity"

internal class TodayTasksWidget : GlanceAppWidget() {

    /** 가로 리사이즈 중 실제 폭을 받아 2×2와 4×2 배치를 고른다. */
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repository = context.widgetEntryPoint().widgetTasks()
        // 세션이 사는 동안 이 함수는 다시 불리지 않는다 — 바깥에서 한 번 읽어 두면 그 값이 세션
        // 수명 내내 얼어붙어 갱신이 화면에 닿지 않는다. 그래서 컴포지션이 직접 관찰하고, 첫
        // 프레임만 여기서 읽어 빈 상태가 깜빡이지 않게 한다.
        val initial = repository.load()
        provideContent {
            val tasks by repository.observe().collectAsState(initial)
            val checkFeedback = remember { WidgetCheckFeedbackState() }
            val actionScope = rememberCoroutineScope()
            TodayTasksWidgetContent(
                tasks = tasks,
                checkingTaskIds = checkFeedback.taskIds,
                onCheckTask = { taskId ->
                    if (checkFeedback.begin(taskId)) {
                        actionScope.launch {
                            try {
                                delay(CHECK_FEEDBACK_MILLIS)
                                repository.markDone(taskId)
                            } finally {
                                checkFeedback.finish(taskId)
                            }
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun TodayTasksWidgetContent(
    tasks: List<WidgetTask>,
    checkingTaskIds: Set<String>,
    onCheckTask: (String) -> Unit,
) {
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
            // 헤더·빈 상태·여백은 앱 홈만 연다. 안쪽의 `+`·제목·체크박스가 자기 영역을 가져간다.
            .clickable(openApp(widgetHomeUri()))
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
                checkingTaskIds = checkingTaskIds,
                onCheckTask = onCheckTask,
            )
        }
    }
}
