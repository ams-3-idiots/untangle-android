package com.untangle.feature.widget.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.size
import com.untangle.feature.widget.R
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.presentation.CheckTaskAction
import com.untangle.feature.widget.presentation.CheckedTaskIdKey
import com.untangle.feature.widget.presentation.WidgetColors

/** 체크와 제목 동작 영역을 분리하고, 접근성 라벨에는 대상 제목을 포함한다. */
@Composable
internal fun WidgetCheckbox(task: WidgetTask, size: Dp) {
    Image(
        provider = ImageProvider(R.drawable.ic_widget_checkbox),
        contentDescription = LocalContext.current.getString(R.string.widget_cd_check, task.title),
        colorFilter = ColorFilter.tint(WidgetColors.checkbox),
        modifier = GlanceModifier
            .size(size)
            .clickable(
                actionRunCallback<CheckTaskAction>(
                    actionParametersOf(CheckedTaskIdKey to task.id),
                ),
            ),
    )
}
