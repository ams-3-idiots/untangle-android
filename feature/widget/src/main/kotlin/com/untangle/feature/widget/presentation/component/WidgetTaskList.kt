package com.untangle.feature.widget.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.glance.GlanceModifier
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxWidth
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.presentation.WidgetLayout
import com.untangle.feature.widget.presentation.WidgetMetrics
import com.untangle.feature.widget.presentation.fittingRowCount

/**
 * 목록의 자식은 줄 하나당 하나다 — 구분선·여백을 형제로 두면 자식 수가 두 배가 되어 Glance 의
 * 컨테이너 상한에 걸리고, 넘친 줄만 조용히 사라져 마지막 구분선이 홀로 남는다. 그래서 구분선은
 * [WidgetTaskRow] 안에 있다.
 */
@Composable
internal fun WidgetTaskList(
    layout: WidgetLayout,
    metrics: WidgetMetrics,
    rows: List<WidgetTask>,
    listHeight: Dp,
    checkingTaskIds: Set<String>,
    onCheckTask: (String) -> Unit,
) {
    val visible = metrics.fittingRowCount(listHeight, rows)
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        rows.take(visible).forEachIndexed { index, task ->
            WidgetTaskRow(
                layout = layout,
                metrics = metrics,
                task = task,
                last = index == visible - 1,
                checking = task.id in checkingTaskIds,
                onCheckTask = onCheckTask,
            )
        }
    }
}
