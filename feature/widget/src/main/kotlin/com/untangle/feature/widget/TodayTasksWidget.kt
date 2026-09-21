package com.untangle.feature.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.untangle.core.common.time.toWallClockTime
import com.untangle.feature.widget.di.widgetEntryPoint
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 읽기 상한 — 지원하는 가장 큰 위젯이 그릴 수 있는 줄 수 **이상**이어야 한다. 그 최대는
 * `res/xml/today_tasks_widget_info.xml` 의 `maxResizeHeight` 가 정하므로 그 값을 키우면 이 값도
 * 함께 키운다. 더 작으면 큰 위젯의 아래쪽 줄이 데이터가 모자라 비는데, 그 빈 줄은 할 일이 없어서
 * 빈 것과 화면에서 구분되지 않는다.
 */
internal const val WIDGET_READ_LIMIT = 12

internal class TodayTasksWidget : GlanceAppWidget() {

    /** 등재한 크기가 아니라 런처가 준 실제 크기로 그린다 — 줄 수를 그 높이에서 뽑아야 한다. */
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val tasks = context.widgetEntryPoint().widgetTasks().load(WIDGET_READ_LIMIT)
        provideContent { TodayTasksWidgetContent(tasks) }
    }
}

@Composable
private fun TodayTasksWidgetContent(tasks: WidgetTasks) {
    GlanceTheme {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.widgetBackground)
                .padding(16.dp),
        ) {
            WidgetHeader(remainingCount = tasks.remainingCount)
            Spacer(GlanceModifier.height(12.dp))
            tasks.rows.forEach { task -> WidgetTaskRow(task) }
        }
    }
}

@Composable
private fun WidgetHeader(remainingCount: Int) {
    Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
        Text(
            text = LocalContext.current.getString(R.string.widget_header_title),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Spacer(GlanceModifier.width(4.dp))
        Text(
            text = remainingCount.toString(),
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
        )
    }
}

@Composable
private fun WidgetTaskRow(task: WidgetTask) {
    Column(modifier = GlanceModifier.padding(bottom = 10.dp)) {
        Text(
            text = task.title,
            maxLines = 1,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp),
        )
        task.remindAt?.let { at ->
            Text(
                text = TIME_FORMAT.format(at.toWallClockTime()),
                maxLines = 1,
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
            )
        }
    }
}

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.ROOT)
