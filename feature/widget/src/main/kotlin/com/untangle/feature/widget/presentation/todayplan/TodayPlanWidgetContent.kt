package com.untangle.feature.widget.presentation.todayplan

import android.content.Context
import android.graphics.Paint
import android.util.TypedValue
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
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.Text
import com.untangle.core.common.time.appLocale
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.deeplink.Source
import com.untangle.feature.widget.R
import com.untangle.feature.widget.domain.model.WidgetKind
import com.untangle.feature.widget.domain.model.WidgetTask
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil
import com.untangle.feature.widget.presentation.util.WIDGET_MAX_ROWS
import com.untangle.feature.widget.presentation.util.WIDGET_SPACE2
import com.untangle.feature.widget.presentation.util.WIDGET_SPACE3
import com.untangle.feature.widget.presentation.util.WIDGET_SPACE4
import com.untangle.feature.widget.presentation.component.WidgetEmptyList
import com.untangle.feature.widget.presentation.util.WidgetLayout
import com.untangle.feature.widget.presentation.util.WidgetMetrics
import com.untangle.feature.widget.presentation.util.fittingRowCount
import com.untangle.feature.widget.presentation.component.WIDGET_CORNER_RADIUS
import com.untangle.feature.widget.presentation.component.WidgetAddButton
import com.untangle.feature.widget.presentation.component.WidgetCheckbox
import com.untangle.feature.widget.presentation.designsystem.WidgetColors
import com.untangle.feature.widget.presentation.designsystem.WidgetTypography
import com.untangle.feature.widget.presentation.util.openApp

/**
 * 2셀(168dp)과 3셀(256dp) 시안 폭의 가운데. 5열 런처의 3셀(약 204dp)은 넓은 배치의 제목이 잘려
 * 좁은 배치로 그린다.
 */
private val TODAY_PLAN_WIDE_MIN_WIDTH = 212.dp

private val BLOCK_GAP = 6.dp
private val BLOCK_CORNER_RADIUS = 6.dp
private val BLOCK_MARKER_WIDTH = 3.dp
private val BLOCK_CHECK_WIDTH = 28.dp
private val TIME_GAP = WIDGET_SPACE2

internal fun todayPlanLayoutFor(width: Dp): WidgetLayout =
    if (width >= TODAY_PLAN_WIDE_MIN_WIDTH) WidgetLayout.Wide else WidgetLayout.Compact

/** 앱 언어와 기기의 12시간 설정에 관계없이 24시간 표기다. */
internal fun todayPlanTimeLabel(time: LocalTime): String =
    time.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))

/**
 * 그리는 치수와 줄 수를 세는 치수가 같은 자리에서 나온다. 글자에서 나온 높이(`RemoteViews` 실측 12sp 19dp ·
 * 14sp 22dp · 24sp 38dp의 비율로 13sp 21dp · 26sp 41dp)에만 글꼴 배율을 곱한다.
 */
internal class TodayPlanMetrics(private val fontScale: Float) {
    val blockHeight: Dp = maxOf(28.dp, 21.dp * fontScale + 6.dp)
    val dateHeight: Dp = (19.dp + 41.dp) * fontScale

    /** 시안의 시각 열은 "13:00" 폭이다. "언제든지"가 보이면 그 글자 폭까지만 넓혀 카드가 시안보다 밀리지 않는다. */
    fun timeWidth(anytimeWidth: Dp?): Dp = maxOf(36.dp * fontScale, anytimeWidth ?: 0.dp)

    fun listHeight(layout: WidgetLayout, widgetHeight: Dp): Dp = when (layout) {
        WidgetLayout.Compact -> widgetHeight - WIDGET_SPACE4 * 2 - maxOf(dateHeight, 28.dp) - WIDGET_SPACE3
        WidgetLayout.Wide -> widgetHeight - WIDGET_SPACE4 * 2
    }

    /** 마지막 줄을 잘라 그리지 않고, 넘친 행이 있다는 표시도 두지 않는다. */
    fun fittingRowCount(listHeight: Dp, rowCount: Int): Int {
        val fits = ((listHeight + BLOCK_GAP) / (blockHeight + BLOCK_GAP)).toInt()
        return fits.coerceIn(0, minOf(rowCount, WIDGET_MAX_ROWS))
    }
}

@Composable
internal fun TodayPlanWidgetContent(
    day: LocalDate,
    tasks: List<WidgetTask>,
    checkFrames: Map<String, Int>,
    planLinks: PlanLinks,
    onCheckTask: (WidgetTask, Int) -> Unit,
) {
    val size = LocalSize.current
    val layout = todayPlanLayoutFor(size.width)
    val fontScale = LocalContext.current.resources.configuration.fontScale
    val metrics = TodayPlanMetrics(fontScale)
    val listHeight = metrics.listHeight(layout, size.height)
    val source = Source.Widget(tasks.size, WidgetKind.TodayPlan.wire)
    val visible = tasks.take(metrics.fittingRowCount(listHeight, tasks.size))

    val list = @Composable {
        if (tasks.isEmpty()) {
            WidgetEmptyList(layout = layout, metrics = WidgetMetrics.of(layout, fontScale), listHeight = listHeight)
        } else {
            TodayPlanList(
                layout = layout,
                metrics = metrics,
                rows = visible,
                checkFrames = checkFrames,
                onCheckTask = onCheckTask,
            )
        }
    }

    // 체크박스 밖의 모든 자리(머리·날짜 칸·행 제목·빈 상태·여백)는 계획 탭의 오늘을 연다.
    val container = GlanceModifier
        .fillMaxSize()
        .appWidgetBackground()
        .background(WidgetColors.surface)
        .cornerRadius(WIDGET_CORNER_RADIUS)
        .clickable(openApp(planLinks.today(source)))
        .padding(WIDGET_SPACE4)

    when (layout) {
        WidgetLayout.Compact -> Column(modifier = container) {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                CalendarDate(day)
                Spacer(GlanceModifier.defaultWeight())
                WidgetAddButton(compact = true, link = planLinks.add(source))
            }
            Spacer(GlanceModifier.height(WIDGET_SPACE3))
            // 목록은 바닥에 붙고, 빈 상태는 남은 자리 가운데에 선다.
            Box(
                modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
                contentAlignment = Alignment.BottomStart,
            ) { list() }
        }

        WidgetLayout.Wide -> Row(modifier = container) {
            Column(modifier = GlanceModifier.width(48.dp).fillMaxHeight()) {
                CalendarDate(day)
                Spacer(GlanceModifier.defaultWeight())
                WidgetAddButton(compact = true, link = planLinks.add(source))
            }
            Spacer(GlanceModifier.width(WIDGET_SPACE3))
            Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) { list() }
        }
    }
}

/** 요일은 iOS와 같은 긴 이름("화요일")이다. */
@Composable
private fun CalendarDate(day: LocalDate) {
    val locale = LocalContext.current.appLocale()
    Column {
        Text(text = day.dayOfWeek.getDisplayName(TextStyle.FULL, locale), maxLines = 1, style = WidgetTypography.calendarWeekday)
        Text(text = day.dayOfMonth.toString(), maxLines = 1, style = WidgetTypography.calendarDate)
    }
}

/** 자식은 줄 하나당 하나다 — 행 사이 여백은 행이 품는다. */
@Composable
private fun TodayPlanList(
    layout: WidgetLayout,
    metrics: TodayPlanMetrics,
    rows: List<WidgetTask>,
    checkFrames: Map<String, Int>,
    onCheckTask: (WidgetTask, Int) -> Unit,
) {
    val context = LocalContext.current
    val anytime = context.getString(R.string.widget_today_plan_anytime)
    val timeWidth = metrics.timeWidth(anytimeWidth = if (rows.any { it.startTime == null }) context.calendarTimeWidth(anytime) else null)
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        rows.forEachIndexed { index, task ->
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(bottom = if (index == rows.lastIndex) 0.dp else BLOCK_GAP),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                if (layout == WidgetLayout.Wide) {
                    Text(
                        text = task.startTime?.let(::todayPlanTimeLabel) ?: anytime,
                        maxLines = 1,
                        style = WidgetTypography.calendarTime,
                        modifier = GlanceModifier.width(timeWidth),
                    )
                    Spacer(GlanceModifier.width(TIME_GAP))
                }
                TodayPlanBlock(
                    task = task,
                    height = metrics.blockHeight,
                    checkFrame = checkFrames[task.id],
                    onCheck = { onCheckTask(task, index) },
                )
            }
        }
    }
}

/**
 * 시각 글자가 그려질 폭. 언어마다 "언제든지" 길이가 달라 고정값을 두지 않고 기본 글꼴로 잰다 — `RemoteViews`의
 * 글자도 기본 글꼴이다. 반올림으로 잘리지 않게 1dp를 더한다.
 */
private fun Context.calendarTimeWidth(text: String): Dp {
    val metrics = resources.displayMetrics
    val paint = Paint().apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, checkNotNull(WidgetTypography.calendarTime.fontSize).value, metrics)
    }
    return (ceil(paint.measureText(text) / metrics.density) + 1).dp
}

/** 진행 중인 할 일도 같은 색이다. 막대의 길이·높이로 소요시간을 나타내지 않는다. */
@Composable
private fun RowScope.TodayPlanBlock(task: WidgetTask, height: Dp, checkFrame: Int?, onCheck: () -> Unit) {
    Row(
        modifier = GlanceModifier
            .defaultWeight()
            .height(height)
            .background(WidgetColors.calendarBlock)
            .cornerRadius(BLOCK_CORNER_RADIUS),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Spacer(
            GlanceModifier
                .width(BLOCK_MARKER_WIDTH)
                .fillMaxHeight()
                .background(WidgetColors.calendarBlockMarker),
        )
        // 16dp 글리프보다 넓게 누를 자리를 잡는다. 이 칸 밖은 계획 탭의 오늘로 간다.
        Box(
            modifier = GlanceModifier.width(BLOCK_CHECK_WIDTH).fillMaxHeight().clickable(onCheck),
            contentAlignment = Alignment.Center,
        ) {
            WidgetCheckbox(task = task, size = 16.dp, checkFrame = checkFrame, onClick = onCheck)
        }
        Text(
            text = task.title,
            maxLines = 1,
            style = WidgetTypography.calendarTitle,
            modifier = GlanceModifier.defaultWeight(),
        )
    }
}
