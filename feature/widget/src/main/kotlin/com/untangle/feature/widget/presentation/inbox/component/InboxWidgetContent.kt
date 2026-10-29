package com.untangle.feature.widget.presentation.inbox.component

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.Text
import com.untangle.core.common.time.appLocale
import com.untangle.core.common.time.formatClock
import com.untangle.feature.widget.R
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.presentation.component.WIDGET_CORNER_RADIUS
import com.untangle.feature.widget.presentation.WIDGET_SPACE1
import com.untangle.feature.widget.presentation.WIDGET_SPACE3
import com.untangle.feature.widget.presentation.component.WidgetAddButton
import com.untangle.feature.widget.presentation.component.WidgetCheckbox
import com.untangle.feature.widget.presentation.component.WidgetEmptyList
import com.untangle.feature.widget.presentation.WidgetLayout
import com.untangle.feature.widget.presentation.WidgetMetrics
import com.untangle.feature.widget.presentation.designsystem.WidgetColors
import com.untangle.feature.widget.presentation.designsystem.WidgetTypography
import com.untangle.feature.widget.presentation.fittingRowCount
import com.untangle.feature.widget.presentation.util.openApp
import com.untangle.feature.widget.presentation.widgetLayoutFor
import java.text.NumberFormat
import java.time.LocalTime

/** 보관함 위젯이 여는 링크. 인자는 머리 숫자다. `+` 만 [add] 이고 머리·빈 상태·여백·행 제목은 모두 [home] 이다. */
internal class InboxWidgetLinks(
    val home: (remainingCount: Int) -> Uri,
    val add: (remainingCount: Int) -> Uri,
)

@Composable
internal fun InboxWidgetContent(
    tasks: List<WidgetTask>,
    checkFrames: Map<String, Int>,
    links: InboxWidgetLinks,
    onCheckTask: (WidgetTask, Int) -> Unit,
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
            // 헤더·빈 상태·여백은 할 일 탭을 연다. 안쪽의 `+`·제목·체크박스가 자기 영역을 가져간다.
            .clickable(openApp(links.home(tasks.size)))
            .padding(metrics.padding),
    ) {
        InboxHeader(layout = layout, remainingCount = tasks.size, links = links)
        Spacer(GlanceModifier.height(metrics.headerGap))
        if (tasks.isEmpty()) {
            WidgetEmptyList(layout = layout, metrics = metrics, listHeight = listHeight)
        } else {
            InboxTaskList(
                layout = layout,
                metrics = metrics,
                rows = tasks,
                listHeight = listHeight,
                checkFrames = checkFrames,
                links = links,
                onCheckTask = onCheckTask,
            )
        }
    }
}

/**
 * 남은 개수가 0 이면 숫자를 빼고 제목만 남긴다 — 0 으로 적으면 "할 일이 없음"과 "숫자가 0인
 * 목록"이 같은 화면에 함께 있게 된다.
 */
@Composable
private fun InboxHeader(layout: WidgetLayout, remainingCount: Int, links: InboxWidgetLinks) {
    val context = LocalContext.current
    val compact = layout == WidgetLayout.Compact
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = context.getString(R.string.widget_inbox_title),
            style = WidgetTypography.header,
        )
        if (remainingCount > 0) {
            Spacer(GlanceModifier.width(WIDGET_SPACE1))
            Text(
                text = NumberFormat.getIntegerInstance(context.appLocale()).format(remainingCount),
                style = if (compact) WidgetTypography.compactCount else WidgetTypography.wideCount,
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        WidgetAddButton(compact = compact, link = links.add(remainingCount))
    }
}

/**
 * 목록의 자식은 줄 하나당 하나다 — 구분선·여백을 형제로 두면 자식 수가 두 배가 되어 Glance 의
 * 컨테이너 상한에 걸리고, 넘친 줄만 조용히 사라져 마지막 구분선이 홀로 남는다. 그래서 구분선은
 * [InboxTaskRow] 안에 있다.
 */
@Composable
private fun InboxTaskList(
    layout: WidgetLayout,
    metrics: WidgetMetrics,
    rows: List<WidgetTask>,
    listHeight: Dp,
    checkFrames: Map<String, Int>,
    links: InboxWidgetLinks,
    onCheckTask: (WidgetTask, Int) -> Unit,
) {
    val visible = metrics.fittingRowCount(listHeight, rows)
    val rowLink = links.home(rows.size)
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        rows.take(visible).forEachIndexed { index, task ->
            InboxTaskRow(
                layout = layout,
                metrics = metrics,
                task = task,
                rowLink = rowLink,
                last = index == visible - 1,
                checkFrame = checkFrames[task.id],
                onCheck = { onCheckTask(task, index) },
            )
        }
    }
}

/**
 * 목록의 자식 하나. 행 사이 여백·구분선을 행이 스스로 품는다 — 목록 컨테이너의 자식 수가 줄 수와
 * 같아야 Glance 의 자식 상한이 줄 수와 같은 뜻이 된다.
 */
@Composable
private fun InboxTaskRow(
    layout: WidgetLayout,
    metrics: WidgetMetrics,
    task: WidgetTask,
    rowLink: Uri,
    last: Boolean,
    checkFrame: Int?,
    onCheck: () -> Unit,
) {
    when (layout) {
        WidgetLayout.Compact -> CompactTaskRow(
            task = task,
            rowLink = rowLink,
            textGap = metrics.rowTextGap,
            bottomGap = if (last) 0.dp else metrics.rowSeparator,
            checkFrame = checkFrame,
            onCheck = onCheck,
        )

        WidgetLayout.Wide -> Column(modifier = GlanceModifier.fillMaxWidth()) {
            WideTaskRow(task, rowLink, metrics.rowVerticalPadding, checkFrame, onCheck)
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
    rowLink: Uri,
    bottomGap: Dp,
    textGap: Dp,
    checkFrame: Int?,
    onCheck: () -> Unit,
) {
    Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = bottomGap)) {
        WidgetCheckbox(
            task = task,
            size = 22.dp,
            checkFrame = checkFrame,
            onClick = onCheck,
        )
        Spacer(GlanceModifier.width(WIDGET_SPACE3))
        Column(
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(openApp(rowLink)),
        ) {
            TaskTitle(task.title)
            // 시각이 없는 행은 그 자리를 비우고 제목만 그린다 — 대체 문구를 넣지 않는다.
            task.startTime?.let { time ->
                Spacer(GlanceModifier.height(textGap))
                TaskTime(time = time)
            }
        }
    }
}

@Composable
private fun WideTaskRow(
    task: WidgetTask,
    rowLink: Uri,
    verticalPadding: Dp,
    checkFrame: Int?,
    onCheck: () -> Unit,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = verticalPadding),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        WidgetCheckbox(
            task = task,
            size = 26.dp,
            checkFrame = checkFrame,
            onClick = onCheck,
        )
        Spacer(GlanceModifier.width(WIDGET_SPACE3))
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(openApp(rowLink)),
        ) {
            TaskTitle(task.title)
        }
        task.startTime?.let { time ->
            Spacer(GlanceModifier.width(WIDGET_SPACE3))
            TaskTime(time = time)
        }
    }
}

@Composable
private fun TaskTitle(title: String) {
    Text(
        text = title,
        maxLines = 1,
        style = WidgetTypography.taskTitle,
    )
}

/** 행에 싣는 시각은 시작 시각이다 — 위젯의 읽기 계약에 알림 시각도 마감 축도 기한 상태도 없다. */
@Composable
private fun TaskTime(time: LocalTime) {
    Text(
        text = LocalContext.current.inboxTimeLabel(time),
        maxLines = 1,
        style = WidgetTypography.taskTime,
    )
}

internal fun Context.inboxTimeLabel(time: LocalTime): String = formatClock(time, appLocale())
