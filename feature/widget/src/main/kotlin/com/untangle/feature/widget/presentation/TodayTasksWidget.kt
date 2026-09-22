package com.untangle.feature.widget.presentation

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.untangle.core.common.time.toWallClockTime
import com.untangle.feature.widget.R
import com.untangle.feature.widget.data.di.widgetEntryPoint
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.domain.model.WidgetTasks
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 목록이 그릴 수 있는 줄 수의 상한. Glance 컨테이너 하나가 담는 자식 수가 열로 묶여 있어서다 —
 * 넘긴 자식은 **조용히 사라진다**(빌드도 런타임도 알려주지 않고 화면에서만 줄이 빈다).
 */
internal const val WIDGET_MAX_ROWS = 10

internal class TodayTasksWidget : GlanceAppWidget() {

    /** 등재한 크기가 아니라 런처가 준 실제 크기로 그린다 — 줄 수를 그 높이에서 뽑아야 한다. */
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
            tasks.rows.take(WIDGET_MAX_ROWS).forEach { task -> TaskRow(task) }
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
private fun TaskRow(task: WidgetTask) {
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

