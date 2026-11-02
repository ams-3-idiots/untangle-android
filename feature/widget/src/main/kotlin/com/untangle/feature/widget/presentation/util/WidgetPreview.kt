package com.untangle.feature.widget.presentation.util

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.SizeMode
import com.untangle.feature.widget.R
import com.untangle.feature.widget.domain.model.WidgetTask
import java.time.LocalTime

/** 위젯 선택 목록의 미리보기 크기 — 목록 위젯 시안의 2×2·4×2다. */
internal val TASK_LIST_PREVIEW_SIZE_MODE = SizeMode.Responsive(setOf(DpSize(168.dp, 276.dp), DpSize(344.dp, 276.dp)))

/** 위젯 선택 목록에 그리는 예시 할 일. 사용자의 할 일을 싣지 않는다 — 미리보기는 런처가 저장해 둔다. */
internal fun previewTasks(context: Context, timed: Boolean): List<WidgetTask> = listOf(
    R.string.widget_preview_task_assignment to LocalTime.of(13, 0),
    R.string.widget_preview_task_hospital to LocalTime.of(15, 0),
    R.string.widget_preview_task_meeting to LocalTime.of(17, 0),
).mapIndexed { index, (title, time) ->
    WidgetTask(id = "preview-$index", title = context.getString(title), startTime = time.takeIf { timed })
}
