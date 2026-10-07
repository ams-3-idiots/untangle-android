package com.untangle.feature.widget.presentation

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.untangle.feature.widget.domain.model.WidgetTask
import java.io.File
import java.time.Instant
import org.junit.Test

private val COMPACT_SPEC_SIZE = 168.dp to 276.dp
private val WIDE_SPEC_SIZE = 344.dp to 276.dp

/**
 * 위젯 정보 XML 이 허용하는 세로 범위. 값을 베끼지 않고 파일에서 읽는다 — 베껴 두면 XML 만 고친
 * 변경이 이 테스트를 그대로 지나간다.
 */
private val WIDGET_INFO = File("src/main/res/xml/today_tasks_widget_info.xml")
private val MIN_HEIGHT by lazy { WIDGET_INFO.dpAttribute("minHeight") }

private const val DEFAULT_FONT_SCALE = 1f

class WidgetMetricsTest {

    @Test
    fun widgetLayoutFor_picksTheLayoutFromWidthAlone() {
        assertThat(widgetLayoutFor(COMPACT_SPEC_SIZE.first)).isEqualTo(WidgetLayout.Compact)
        assertThat(widgetLayoutFor(WIDE_SPEC_SIZE.first)).isEqualTo(WidgetLayout.Wide)
    }

    @Test
    fun fittingRowCount_usesTheTypographyHeight_atBothSpecSizes() {
        // 시안의 목록: 시각이 있는 행 셋과 없는 행 둘.
        val rows = tasks(withTime = 3, withoutTime = 2)

        listOf(COMPACT_SPEC_SIZE to 3, WIDE_SPEC_SIZE to 4).forEach { (size, expected) ->
            val (width, height) = size
            val metrics = metrics(widgetLayoutFor(width))

            assertThat(metrics.fittingRowCount(metrics.listHeight(height), rows)).isEqualTo(expected)
        }
    }

    @Test
    fun fittingRowCount_atSpecSizes_accountsForTimeLinesAndSeparators() {
        val compact = metrics(WidgetLayout.Compact)
        val wide = metrics(WidgetLayout.Wide)
        val timed = tasks(withTime = 10, withoutTime = 0)
        val untimed = tasks(withTime = 0, withoutTime = 10)

        assertThat(compact.fittingRowCount(compact.listHeight(COMPACT_SPEC_SIZE.second), timed))
            .isEqualTo(3)
        assertThat(compact.fittingRowCount(compact.listHeight(COMPACT_SPEC_SIZE.second), untimed))
            .isEqualTo(5)
        assertThat(wide.fittingRowCount(wide.listHeight(WIDE_SPEC_SIZE.second), timed))
            .isEqualTo(4)
        assertThat(wide.fittingRowCount(wide.listHeight(WIDE_SPEC_SIZE.second), untimed))
            .isEqualTo(4)
    }

    @Test
    fun fittingRowCount_compactLargeFont_keepsSpacingOutsideFontScaling() {
        val metrics = metrics(WidgetLayout.Compact, fontScale = 1.5f)
        val rows = tasks(withTime = 6, withoutTime = 0)

        assertThat(metrics.fittingRowCount(247.5.dp, rows)).isEqualTo(3)
        assertThat(metrics.fittingRowCount(246.5.dp, rows)).isEqualTo(2)
    }

    @Test
    fun widgetInfo_keepsBothLayoutsAtTwoRowsHigh() {
        assertThat(MIN_HEIGHT).isEqualTo(110.dp)
        assertThat(WIDGET_INFO.attribute("resizeMode")).isEqualTo("horizontal")
        assertThat(WIDGET_INFO.attribute("targetCellHeight")).isEqualTo("2")
        assertThat(WIDGET_INFO.readText()).doesNotContain("minResizeHeight")
        assertThat(WIDGET_INFO.readText()).doesNotContain("maxResizeHeight")
    }

    @Test
    fun fittingRowCount_isAtLeastOne_atTheSmallestAllowedHeight() {
        WidgetLayout.entries.forEach { layout ->
            val metrics = metrics(layout)
            val tallestRow = tasks(withTime = 1, withoutTime = 0)

            // 한 줄도 안 들어가면 헤더는 남은 개수를 말하는데 목록은 비어 있다.
            assertThat(metrics.fittingRowCount(metrics.listHeight(COMPACT_SPEC_SIZE.second), tallestRow))
                .isAtLeast(1)
        }
    }

    @Test
    fun fittingRowCount_shrinksWhenTheUserEnlargesTheSystemFont() {
        val (width, height) = COMPACT_SPEC_SIZE
        val rows = tasks(withTime = 3, withoutTime = 2)
        val layout = widgetLayoutFor(width)

        val atDefault = metrics(layout).let { it.fittingRowCount(it.listHeight(height), rows) }
        val atLargeFont = metrics(layout, fontScale = 1.5f)
            .let { it.fittingRowCount(it.listHeight(height), rows) }

        // 글자만 커지고 행 높이가 고정이면 계산이 담을 수 있다고 한 줄이 화면에서 잘린다.
        assertThat(atLargeFont).isLessThan(atDefault)
    }

    @Test
    fun fittingRowCount_roundsDown_soTheLastRowIsNeverClipped() {
        val metrics = metrics(WidgetLayout.Wide)
        val rows = tasks(withTime = 6, withoutTime = 0)
        val threeRows = metrics.rowHeight(hasTime = true) * 3 + metrics.rowSeparator * 2

        // 세 줄에 1dp 모자라면 두 줄이다 — 올림하면 마지막 줄이 잘려 할 일 하나가 반쯤 가려진다.
        assertThat(metrics.fittingRowCount(threeRows - 1.dp, rows)).isEqualTo(2)
        assertThat(metrics.fittingRowCount(threeRows, rows)).isEqualTo(3)
    }

    @Test
    fun fittingRowCount_countsShortRows_thatATallestRowDivisionWouldDrop() {
        val metrics = metrics(WidgetLayout.Compact)
        val listHeight = metrics.listHeight(COMPACT_SPEC_SIZE.second)

        val allTimed = metrics.fittingRowCount(listHeight, tasks(withTime = 6, withoutTime = 0))
        val noneTimed = metrics.fittingRowCount(listHeight, tasks(withTime = 0, withoutTime = 6))

        // 가장 높은 행으로 나누면 시각 없는 행만 있는 위젯이 담을 수 있는 줄을 비워 둔다.
        assertThat(noneTimed).isGreaterThan(allTimed)
    }

    @Test
    fun fittingRowCount_stopsAtTheContainerChildLimit_evenWhenHeightAllowsMore() {
        val metrics = metrics(WidgetLayout.Compact)
        val plenty = tasks(withTime = 0, withoutTime = WIDGET_MAX_ROWS * 3)
        // 상한을 넘긴 자식은 조용히 사라진다 — 높이가 허락해도 그만큼만 센다.
        val roomForEveryRow = metrics.rowHeight(hasTime = true) * plenty.size

        assertThat(metrics.fittingRowCount(roomForEveryRow, plenty)).isEqualTo(WIDGET_MAX_ROWS)
    }

    @Test
    fun emptyList_keepsTheIllustration_atTheFixedHeight() {
        WidgetLayout.entries.forEach { layout ->
            val metrics = metrics(layout)

            // 고정된 2행 높이는 시안의 일러스트와 문구를 함께 담는다.
            assertThat(metrics.emptyListContent(metrics.listHeight(COMPACT_SPEC_SIZE.second)))
                .isEqualTo(EmptyListContent.IllustrationAndText)
        }
    }

    @Test
    fun emptyList_keepsOnlyTheTitle_whenALargeFontLeavesNoRoomForTheMessage() {
        val metrics = metrics(WidgetLayout.Wide, fontScale = 3f)

        // 안내까지 그리면 제목이 밀려 잘린다 — 읽어야 할 것은 제목이다.
        assertThat(metrics.emptyListContent(metrics.listHeight(WIDE_SPEC_SIZE.second)))
            .isEqualTo(EmptyListContent.TitleOnly)
    }

    private fun metrics(layout: WidgetLayout, fontScale: Float = DEFAULT_FONT_SCALE) =
        WidgetMetrics.of(layout, fontScale)

    private fun tasks(withTime: Int, withoutTime: Int): List<WidgetTask> =
        List(withTime) { task(id = "t$it", remindAt = Instant.EPOCH) } +
            List(withoutTime) { task(id = "n$it", remindAt = null) }

    private fun task(id: String, remindAt: Instant?) =
        WidgetTask(
            id = id,
            title = "task-$id",
            remindAt = remindAt,
            plannedFor = "2026-06-01",
        )
}

private fun File.dpAttribute(name: String): Dp {
    val match = Regex("""android:$name="(\d+)dp"""").find(readText())
    return checkNotNull(match) { "$path 에 android:$name 이 없다" }.groupValues[1].toInt().dp
}

private fun File.attribute(name: String): String {
    val match = Regex("""android:$name="([^"]+)"""").find(readText())
    return checkNotNull(match) { "$path 에 android:$name 이 없다" }.groupValues[1]
}
