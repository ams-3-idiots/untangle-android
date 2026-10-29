package com.untangle.feature.widget.presentation.util

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.feature.widget.domain.model.WidgetTask

internal val WIDGET_SPACE1 = 4.dp
internal val WIDGET_SPACE2 = 8.dp
internal val WIDGET_SPACE3 = 12.dp
internal val WIDGET_SPACE4 = 16.dp

/**
 * 목록이 그릴 수 있는 줄 수의 상한. Glance 컨테이너 하나가 담는 자식 수가 열로 묶여 있어서다 —
 * 넘긴 자식은 **조용히 사라진다**(빌드도 런타임도 알려주지 않고 화면에서만 줄이 빈다). 그래서
 * 목록의 자식은 줄 하나당 하나이고(구분선·여백을 형제로 두지 않는다) 줄 수는 여기서 잘린다.
 */
internal const val WIDGET_MAX_ROWS = 10

/**
 * 배치는 둘뿐이고 **가로 폭 하나**가 그중 하나를 고른다. 세 번째 배치를 만들지 않는다.
 *
 * [Compact] 는 시각을 제목 아래 둘째 줄에 놓고 행 사이에 구분선이 없다. [Wide] 는 시각을 행
 * 오른쪽에 정렬하고 행 사이에 구분선을 둔다.
 */
internal enum class WidgetLayout { Compact, Wide }

/** 두 시안 너비(168dp · 344dp)의 가운데. 여기부터 넓은 배치를 쓴다. */
private val WIDE_LAYOUT_MIN_WIDTH = 256.dp

internal fun widgetLayoutFor(width: Dp): WidgetLayout =
    if (width >= WIDE_LAYOUT_MIN_WIDTH) WidgetLayout.Wide else WidgetLayout.Compact

/** 빈 목록이 그릴 수 있는 것. 제목은 어느 경우에도 그린다. */
internal enum class EmptyListContent { IllustrationAndText, Text, TitleOnly }

/**
 * 화면을 그리는 값과 **줄 수를 세는 값이 같은 자리에서 나온다** — 갈리면 계산은 다섯 줄이라 하고
 * 화면은 네 줄을 그린다.
 *
 * 글자 크기는 `sp` 라 사용자의 글꼴 배율을 탄다. 그래서 **글자에서 나온 높이에만** 배율을 곱하고
 * 컨트롤(체크박스·`+`)은 고정으로 둔다 — 전부 고정 `dp` 로 두면 접근성 글꼴에서 행이 실제보다
 * 커져 마지막 줄이 잘린다.
 */
internal class WidgetMetrics private constructor(
    val padding: Dp,
    val headerGap: Dp,
    /** [WidgetLayout.Compact] 는 행 사이 여백, [WidgetLayout.Wide] 는 구분선 두께. */
    val rowSeparator: Dp,
    val emptyIllustration: Dp,
    val emptyIllustrationGap: Dp,
    private val headerControl: Dp,
    private val headerText: Dp,
    private val rowControl: Dp,
    private val rowTextWithTime: Dp,
    private val rowTextTitleOnly: Dp,
    val rowVerticalPadding: Dp,
    val rowTextGap: Dp,
    private val emptyTitle: Dp,
    /** 제목 아래 안내 한 줄과 그 사이 여백. [WidgetLayout.Compact] 는 안내가 없어 0 이다. */
    private val emptyMessage: Dp,
    private val fontScale: Float,
) {

    val headerHeight: Dp get() = maxOf(headerControl, headerText * fontScale)

    fun rowHeight(hasTime: Boolean): Dp =
        maxOf(
            rowControl,
            (if (hasTime) rowTextWithTime else rowTextTitleOnly) * fontScale +
                (if (hasTime) rowTextGap else 0.dp),
        ) + rowVerticalPadding * 2

    /** 목록이 쓸 수 있는 높이. 헤더와 위아래 여백을 뺀 나머지다. */
    fun listHeight(widgetHeight: Dp): Dp = widgetHeight - padding * 2 - headerHeight - headerGap

    /**
     * 빈 목록에 무엇까지 그릴 수 있는가. 위에서부터 들어가는 가장 큰 것을 고른다 — 최소 크기까지
     * 줄인 위젯이나 큰 글꼴에서는 일러스트가, 그다음엔 안내 문구가 자리를 다 먹어 정작 읽어야 할
     * 제목이 잘린다.
     */
    fun emptyListContent(listHeight: Dp): EmptyListContent {
        val text = (emptyTitle + emptyMessage) * fontScale
        return when {
            listHeight >= emptyIllustration + emptyIllustrationGap + text -> EmptyListContent.IllustrationAndText
            listHeight >= text -> EmptyListContent.Text
            else -> EmptyListContent.TitleOnly
        }
    }

    internal companion object {
        fun of(layout: WidgetLayout, fontScale: Float): WidgetMetrics = when (layout) {
            WidgetLayout.Compact -> WidgetMetrics(
                padding = WIDGET_SPACE4,
                headerGap = WIDGET_SPACE3,
                rowSeparator = WIDGET_SPACE3,
                emptyIllustration = 52.dp,
                emptyIllustrationGap = WIDGET_SPACE3,
                headerControl = 28.dp,
                headerText = 25.dp,
                rowControl = 22.dp,
                rowTextWithTime = 47.dp,
                rowTextTitleOnly = 25.dp,
                rowVerticalPadding = 0.dp,
                rowTextGap = WIDGET_SPACE1,
                emptyTitle = 40.dp,
                emptyMessage = 0.dp,
                fontScale = fontScale,
            )

            WidgetLayout.Wide -> WidgetMetrics(
                padding = WIDGET_SPACE4,
                headerGap = WIDGET_SPACE3,
                rowSeparator = 1.dp,
                emptyIllustration = 60.dp,
                emptyIllustrationGap = WIDGET_SPACE4,
                headerControl = 32.dp,
                headerText = 25.dp,
                rowControl = 26.dp,
                // 넓은 배치는 제목과 시각이 한 줄에 서므로 시각이 있어도 글자 높이가 같다.
                rowTextWithTime = 25.dp,
                rowTextTitleOnly = 25.dp,
                rowVerticalPadding = WIDGET_SPACE2,
                rowTextGap = 0.dp,
                emptyTitle = 24.dp,
                emptyMessage = 44.dp,
                fontScale = fontScale,
            )
        }
    }
}

/**
 * [listHeight] 에 **들어가는 만큼만** 센다. 앞에서부터 쌓다가 넘치는 순간 멈추므로 마지막 줄이
 * 잘리는 쪽이 아니라 여백이 남는 쪽으로 기운다 — 호스트가 보고한 높이는 실제 표시 높이와 어긋날
 * 수 있고, 잘린 줄은 할 일 하나를 반쯤 가리지만 남은 여백은 아무것도 가리지 않는다.
 *
 * 행마다 높이를 묻는 것은 [WidgetLayout.Compact] 의 행이 시각 유무로 높이가 갈리기 때문이다.
 * 가장 높은 행으로 나누면 시각 없는 행만 있는 위젯이 담을 수 있는 줄을 비워 둔다.
 */
internal fun WidgetMetrics.fittingRowCount(listHeight: Dp, rows: List<WidgetTask>): Int {
    var used = 0.dp
    var count = 0
    for (task in rows.take(WIDGET_MAX_ROWS)) {
        val height = rowHeight(hasTime = task.startTime != null)
        val next = if (count == 0) height else used + rowSeparator + height
        if (next > listHeight) break
        used = next
        count++
    }
    return count
}
