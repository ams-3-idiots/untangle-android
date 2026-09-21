package com.untangle.feature.widget.presentation

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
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
import com.untangle.core.designsystem.R as DesignSystemR
import com.untangle.feature.widget.R
import com.untangle.feature.widget.data.di.widgetEntryPoint
import com.untangle.feature.widget.domain.model.WidgetTask
import java.time.Instant

private val WIDGET_CORNER_RADIUS = 28.dp

internal class TodayTasksWidget : GlanceAppWidget() {

    /**
     * 등재한 크기 중 하나를 고르게 하지 않고 런처가 준 크기를 그대로 받는다 — 등재한 크기만 보고
     * 줄 수를 정하면 세로로 키운 위젯이 여전히 시안과 같은 줄 수로 그려진다.
     */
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
private fun TodayTasksWidgetContent(tasks: List<WidgetTask>) {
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
            .padding(metrics.padding),
    ) {
        // 빈 상태에서는 개수를 빼고 제목만 남긴다 — 0 으로 적으면 "할 일이 없음"과 "숫자가 0인
        // 목록"이 같은 화면에 함께 있게 된다.
        WidgetHeader(layout = layout, remainingCount = tasks.size)
        Spacer(GlanceModifier.height(metrics.headerGap))
        if (tasks.isEmpty()) {
            WidgetEmptyState(layout = layout, metrics = metrics, listHeight = listHeight)
        } else {
            WidgetTaskList(
                layout = layout,
                metrics = metrics,
                rows = tasks,
                listHeight = listHeight,
            )
        }
    }
}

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
            Spacer(GlanceModifier.width(if (compact) 4.dp else 5.dp))
            Text(
                text = remainingCount.toString(),
                style = TextStyle(
                    color = WidgetColors.secondary,
                    fontSize = if (compact) 12.sp else 13.sp,
                ),
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        WidgetAddButton(compact)
    }
}

/** `+` 는 기본 상태와 빈 상태 모두에 둔다 — 할 일이 없을 때야말로 추가 진입이 필요하다. */
@Composable
private fun WidgetAddButton(compact: Boolean) {
    val diameter = if (compact) 28.dp else 32.dp
    Box(
        modifier = GlanceModifier
            .size(diameter)
            .background(WidgetColors.accent)
            .cornerRadius(diameter / 2),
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

@Composable
private fun WidgetTaskList(
    layout: WidgetLayout,
    metrics: WidgetMetrics,
    rows: List<WidgetTask>,
    listHeight: Dp,
) {
    val visible = metrics.fittingRowCount(listHeight, rows)
    // 목록의 자식은 줄 하나당 하나다 — 구분선·여백을 형제로 두면 자식 수가 두 배가 되어 Glance 의
    // 컨테이너 상한에 걸리고, 넘친 줄만 조용히 사라져 마지막 구분선이 홀로 남는다.
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        rows.take(visible).forEachIndexed { index, task ->
            val last = index == visible - 1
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

/** 라벨이 제목을 받는다 — 어느 할 일을 완료하는 것인지가 읽혀야 한다. */
@Composable
private fun WidgetCheckbox(title: String, size: Dp) {
    Image(
        provider = ImageProvider(R.drawable.ic_widget_checkbox),
        contentDescription = LocalContext.current.getString(R.string.widget_cd_check, title),
        colorFilter = ColorFilter.tint(WidgetColors.checkbox),
        modifier = GlanceModifier.size(size),
    )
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
 * 오늘 할 일을 다 끝낸 경우와 아무것도 적지 않은 경우에 같은 빈 상태를 쓴다 — 두 경우를 가르려면
 * 그날 완료한 행을 함께 읽어야 하는데 위젯의 읽기 계약은 남은 행만 싣는다.
 */
@Composable
private fun WidgetEmptyState(layout: WidgetLayout, metrics: WidgetMetrics, listHeight: Dp) {
    val context = LocalContext.current
    val compact = layout == WidgetLayout.Compact
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        if (metrics.fitsEmptyIllustration(listHeight)) {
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
                Spacer(GlanceModifier.height(4.dp))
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

