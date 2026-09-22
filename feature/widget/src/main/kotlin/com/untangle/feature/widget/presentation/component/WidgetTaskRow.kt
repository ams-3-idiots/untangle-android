package com.untangle.feature.widget.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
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
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.presentation.WidgetColors
import com.untangle.feature.widget.presentation.WidgetLayout
import com.untangle.feature.widget.presentation.WidgetMetrics
import com.untangle.feature.widget.presentation.widgetTimeLabel
import java.time.Instant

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
) {
    when (layout) {
        WidgetLayout.Compact -> CompactTaskRow(
            task = task,
            bottomGap = if (last) 0.dp else metrics.rowSeparator,
        )

        WidgetLayout.Wide -> Column(modifier = GlanceModifier.fillMaxWidth()) {
            WideTaskRow(task)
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
private fun CompactTaskRow(task: WidgetTask, bottomGap: Dp) {
    Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = bottomGap)) {
        WidgetCheckbox(task.title, size = 18.dp)
        Spacer(GlanceModifier.width(8.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            TaskTitle(task.title, fontSize = 13.sp)
            // 시각이 없는 행은 그 자리를 비우고 제목만 그린다 — 대체 문구를 넣지 않는다.
            task.remindAt?.let { at ->
                Spacer(GlanceModifier.height(1.dp))
                TaskTime(at = at, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun WideTaskRow(task: WidgetTask) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        WidgetCheckbox(task.title, size = 22.dp)
        Spacer(GlanceModifier.width(10.dp))
        Box(modifier = GlanceModifier.defaultWeight()) {
            TaskTitle(task.title, fontSize = 15.sp)
        }
        task.remindAt?.let { at ->
            Spacer(GlanceModifier.width(10.dp))
            TaskTime(at = at, fontSize = 13.sp)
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
