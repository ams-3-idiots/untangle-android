package com.untangle.feature.widget.presentation

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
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
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentHeight
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.designsystem.R as DesignSystemR
import com.untangle.feature.widget.R
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.widgetAddUri
import com.untangle.feature.widget.widgetHomeUri
import com.untangle.feature.widget.widgetTaskUri
import java.time.Instant

private val WIDGET_CORNER_RADIUS = 28.dp

@Composable
internal fun TodayTasksWidgetContent(
    tasks: List<WidgetTask>,
    checkFrames: Map<String, Int>,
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
            // 헤더·빈 상태·여백은 앱 홈만 연다. 안쪽의 `+`·제목·체크박스가 자기 영역을 가져간다.
            .clickable(openApp(widgetHomeUri(tasks.size)))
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
                checkFrames = checkFrames,
                onCheckTask = onCheckTask,
            )
        }
    }
}

/** `+` 는 기본 상태와 빈 상태 모두에 둔다 — 할 일이 없을 때야말로 추가 진입이 필요하다. */
@Composable
private fun WidgetAddButton(compact: Boolean, remainingCount: Int) {
    val diameter = if (compact) 28.dp else 32.dp
    Box(
        modifier = GlanceModifier
            .size(diameter)
            .background(WidgetColors.accent)
            .cornerRadius(diameter / 2)
            .clickable(openApp(widgetAddUri(remainingCount))),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(DesignSystemR.drawable.ic_untangle_plus),
            contentDescription = LocalContext.current.getString(R.string.widget_cd_add),
            colorFilter = ColorFilter.tint(WidgetColors.onAccent),
            modifier = GlanceModifier.size(if (compact) 15.dp else 17.dp),
        )
    }
}

/** 체크와 제목 동작 영역을 분리하고, 접근성 라벨에는 대상 제목을 포함한다. */
@Composable
private fun WidgetCheckbox(task: WidgetTask, size: Dp, checkFrame: Int?, onClick: () -> Unit) {
    if (checkFrame != null) {
        Box(
            modifier = GlanceModifier
                .size(size)
                .background(WidgetColors.accent)
                .cornerRadius(size)
                .clickable(onClick),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(DesignSystemR.drawable.ic_untangle_check),
                contentDescription = LocalContext.current.getString(R.string.widget_cd_checked, task.title),
                colorFilter = ColorFilter.tint(WidgetColors.onAccent),
                modifier = GlanceModifier.size(size * checkGlyphFraction(checkFrame)),
            )
        }
    } else {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_checkbox),
            contentDescription = LocalContext.current.getString(R.string.widget_cd_check, task.title),
            colorFilter = ColorFilter.tint(WidgetColors.checkbox),
            modifier = GlanceModifier.size(size).clickable(onClick),
        )
    }
}

/**
 * [WidgetTaskList] 자리에 대신 서는 빈 목록. 오늘 할 일을 다 끝낸 경우와 아무것도 적지 않은
 * 경우에 같은 화면을 쓴다 — 두 경우를 가르려면 그날 완료한 행을 함께 읽어야 하는데 위젯의 읽기
 * 계약은 남은 행만 싣는다.
 */
@Composable
private fun WidgetEmptyList(layout: WidgetLayout, metrics: WidgetMetrics, listHeight: Dp) {
    val context = LocalContext.current
    val compact = layout == WidgetLayout.Compact
    val content = metrics.emptyListContent(listHeight)
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        if (content == EmptyListContent.IllustrationAndText) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_tangle),
                contentDescription = null,
                modifier = GlanceModifier.size(metrics.emptyIllustration),
            )
            Spacer(GlanceModifier.height(metrics.emptyIllustrationGap))
        }
        if (compact) {
            Text(
                text = context.getString(R.string.widget_empty_title_compact),
                style = TextStyle(
                    color = WidgetColors.secondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
            )
        } else {
            Column(
                modifier = GlanceModifier.wrapContentHeight(),
                horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
            ) {
                Text(
                    text = context.getString(R.string.widget_empty_title),
                    style = TextStyle(
                        color = WidgetColors.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                )
                if (content != EmptyListContent.TitleOnly) {
                    Spacer(GlanceModifier.height(WIDGET_SPACE1))
                    Text(
                        text = context.getString(R.string.widget_empty_message),
                        maxLines = 2,
                        style = TextStyle(
                            color = WidgetColors.secondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                        ),
                    )
                }
            }
        }
    }
}

/**
 * 남은 개수가 0 이면 숫자를 빼고 제목만 남긴다 — 0 으로 적으면 "할 일이 없음"과 "숫자가 0인
 * 목록"이 같은 화면에 함께 있게 된다.
 */
@Composable
private fun WidgetHeader(layout: WidgetLayout, remainingCount: Int) {
    val context = LocalContext.current
    val compact = layout == WidgetLayout.Compact
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = context.getString(R.string.widget_header_title),
            style = TextStyle(
                color = WidgetColors.accent,
                fontSize = if (compact) 15.sp else 17.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
        if (remainingCount > 0) {
            Spacer(GlanceModifier.width(WIDGET_SPACE1))
            Text(
                text = remainingCount.toString(),
                style = TextStyle(
                    color = WidgetColors.secondary,
                    fontSize = if (compact) 12.sp else 13.sp,
                ),
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        WidgetAddButton(compact = compact, remainingCount = remainingCount)
    }
}

/**
 * 목록의 자식은 줄 하나당 하나다 — 구분선·여백을 형제로 두면 자식 수가 두 배가 되어 Glance 의
 * 컨테이너 상한에 걸리고, 넘친 줄만 조용히 사라져 마지막 구분선이 홀로 남는다. 그래서 구분선은
 * [WidgetTaskRow] 안에 있다.
 */
@Composable
private fun WidgetTaskList(
    layout: WidgetLayout,
    metrics: WidgetMetrics,
    rows: List<WidgetTask>,
    listHeight: Dp,
    checkFrames: Map<String, Int>,
    onCheckTask: (WidgetTask, Int) -> Unit,
) {
    val visible = metrics.fittingRowCount(listHeight, rows)
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        rows.take(visible).forEachIndexed { index, task ->
            WidgetTaskRow(
                layout = layout,
                metrics = metrics,
                task = task,
                remainingCount = rows.size,
                last = index == visible - 1,
                checkFrame = checkFrames[task.id],
                onCheck = { onCheckTask(task, index) },
            )
        }
    }
}

private const val NOON = 12

/**
 * 목록의 자식 하나. 행 사이 여백·구분선을 행이 스스로 품는다 — 목록 컨테이너의 자식 수가 줄 수와
 * 같아야 Glance 의 자식 상한이 줄 수와 같은 뜻이 된다.
 */
@Composable
private fun WidgetTaskRow(
    layout: WidgetLayout,
    metrics: WidgetMetrics,
    task: WidgetTask,
    remainingCount: Int,
    last: Boolean,
    checkFrame: Int?,
    onCheck: () -> Unit,
) {
    when (layout) {
        WidgetLayout.Compact -> CompactTaskRow(
            task = task,
            remainingCount = remainingCount,
            textGap = metrics.rowTextGap,
            bottomGap = if (last) 0.dp else metrics.rowSeparator,
            checkFrame = checkFrame,
            onCheck = onCheck,
        )

        WidgetLayout.Wide -> Column(modifier = GlanceModifier.fillMaxWidth()) {
            WideTaskRow(task, remainingCount, metrics.rowVerticalPadding, checkFrame, onCheck)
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
    remainingCount: Int,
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
                .clickable(openApp(widgetTaskUri(task.id, task.plannedFor, task.isSample, remainingCount))),
        ) {
            TaskTitle(task.title, fontSize = 15.sp)
            // 시각이 없는 행은 그 자리를 비우고 제목만 그린다 — 대체 문구를 넣지 않는다.
            task.remindAt?.let { at ->
                Spacer(GlanceModifier.height(textGap))
                TaskTime(at = at, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun WideTaskRow(
    task: WidgetTask,
    remainingCount: Int,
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
                .clickable(openApp(widgetTaskUri(task.id, task.plannedFor, task.isSample, remainingCount))),
        ) {
            TaskTitle(task.title, fontSize = 17.sp)
        }
        task.remindAt?.let { at ->
            Spacer(GlanceModifier.width(WIDGET_SPACE3))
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
