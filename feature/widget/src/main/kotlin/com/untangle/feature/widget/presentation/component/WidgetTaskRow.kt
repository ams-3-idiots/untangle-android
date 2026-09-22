package com.untangle.feature.widget.presentation.component

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.untangle.core.common.time.toWallClockTime
import com.untangle.feature.widget.R
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.presentation.WidgetColors
import com.untangle.feature.widget.presentation.WidgetLayout
import com.untangle.feature.widget.presentation.WidgetMetrics
import com.untangle.feature.widget.presentation.openApp
import com.untangle.feature.widget.widgetTaskUri
import java.time.Instant

private const val NOON = 12

/**
 * 목록의 자식 하나. 행 사이 여백·구분선을 행이 스스로 품는다 — 목록 컨테이너의 자식 수가 줄 수와
 * 같아야 Glance 의 자식 상한이 줄 수와 같은 뜻이 된다.
 */
@Composable
internal fun WidgetTaskRow(
    layout: WidgetLayout,
    metrics: WidgetMetrics,
    task: WidgetTask,
    last: Boolean,
    checking: Boolean,
    onCheckTask: (String) -> Unit,
) {
    when (layout) {
        WidgetLayout.Compact -> CompactTaskRow(
            task = task,
            bottomGap = if (last) 0.dp else metrics.rowSeparator,
            checking = checking,
            onCheckTask = onCheckTask,
        )

        WidgetLayout.Wide -> Column(modifier = GlanceModifier.fillMaxWidth()) {
            WideTaskRow(task, checking, onCheckTask)
            if (!last) {
                Spacer(
                    GlanceModifier
                        .fillMaxWidth()
                        .height(metrics.rowSeparator)
                        .background(WidgetColors.divider),
                )
            }
        }
    }
}

@Composable
private fun CompactTaskRow(
    task: WidgetTask,
    bottomGap: Dp,
    checking: Boolean,
    onCheckTask: (String) -> Unit,
) {
    Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = bottomGap)) {
        WidgetCheckbox(
            task = task,
            size = 22.dp,
            checked = checking,
            onClick = { onCheckTask(task.id) },
        )
        Spacer(GlanceModifier.width(10.dp))
        Column(
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(openApp(widgetTaskUri(task.id, task.plannedFor))),
        ) {
            TaskTitle(task.title, fontSize = 15.sp)
            // 시각이 없는 행은 그 자리를 비우고 제목만 그린다 — 대체 문구를 넣지 않는다.
            task.remindAt?.let { at ->
                Spacer(GlanceModifier.height(1.dp))
                TaskTime(at = at, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun WideTaskRow(task: WidgetTask, checking: Boolean, onCheckTask: (String) -> Unit) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        WidgetCheckbox(
            task = task,
            size = 26.dp,
            checked = checking,
            onClick = { onCheckTask(task.id) },
        )
        Spacer(GlanceModifier.width(12.dp))
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(openApp(widgetTaskUri(task.id, task.plannedFor))),
        ) {
            TaskTitle(task.title, fontSize = 17.sp)
        }
        task.remindAt?.let { at ->
            Spacer(GlanceModifier.width(12.dp))
            TaskTime(at = at, fontSize = 14.sp)
        }
    }
}

@Composable
private fun TaskTitle(title: String, fontSize: TextUnit) {
    Text(
        text = title,
        maxLines = 1,
        style = TextStyle(
            color = WidgetColors.title,
            fontSize = fontSize,
            fontWeight = FontWeight.Medium,
        ),
    )
}

/** 행에 싣는 시각은 사용자가 정한 알림 시각이다 — 위젯의 읽기 계약에 마감 축도 기한 상태도 없다. */
@Composable
private fun TaskTime(at: Instant, fontSize: TextUnit) {
    Text(
        text = LocalContext.current.widgetTimeLabel(at),
        maxLines = 1,
        style = TextStyle(color = WidgetColors.secondary, fontSize = fontSize),
    )
}

/**
 * 오전·오후를 앞에 붙인 12시간 표기. 기기의 24시간 설정을 따르지 않는 것은 앱 안의 알림 칩이 같은
 * 표기를 쓰기 때문이다 — 같은 할 일의 시각이 두 자리에서 다르게 읽히면 안 된다.
 */
internal fun Context.widgetTimeLabel(at: Instant): String {
    val time = at.toWallClockTime()
    val hour = (time.hour % NOON).let { if (it == 0) NOON else it }
    return getString(if (time.hour < NOON) R.string.widget_time_am else R.string.widget_time_pm, hour, time.minute)
}
