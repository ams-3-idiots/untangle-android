package com.untangle.feature.widget.presentation

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.composeForPreview
import androidx.glance.appwidget.provideContent
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.EntrySource
import com.untangle.core.deeplink.PlanLinks
import com.untangle.feature.widget.domain.model.WidgetTask
import java.io.File
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-rKR-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetRemoteViewsRenderingTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun compact_remoteViewsShowsThreeUnclippedRows() = render(width = 168, expectedCount = 3)

    @Test
    fun wide_remoteViewsShowsFourUnclippedRows() = render(width = 344, expectedCount = 4)

    @Test
    fun compact_untimedRemoteViewsHasUnclippedRows() =
        render(width = 168, expectedCount = 5, timedCount = 0, taskCount = 6)

    @Test
    fun compact_emptyRemoteViewsHasUnclippedText() = render(width = 168, expectedCount = 0, empty = true)

    @Test
    fun wide_emptyRemoteViewsHasUnclippedText() = render(width = 344, expectedCount = 0, empty = true)

    private fun render(
        width: Int,
        expectedCount: Int,
        empty: Boolean = false,
        timedCount: Int = 3,
        taskCount: Int = 5,
    ) = runBlocking {
        val tasks = (if (empty) emptyList() else (1..taskCount).toList()).map { index ->
            WidgetTask(
                id = "render-$index",
                title = "할 일 $index",
                remindAt = if (index <= timedCount) Instant.parse("2026-10-07T05:00:00Z") else null,
                plannedFor = "2026-10-07",
            )
        }
        val planLinks = object : PlanLinks {
            override fun today(source: EntrySource, remainingCount: Int?): Uri = Uri.EMPTY

            override fun add(source: EntrySource, remainingCount: Int?): Uri = Uri.EMPTY

            override fun task(
                taskId: String,
                source: EntrySource,
                isSample: Boolean,
                remainingCount: Int?,
                reservationId: String?,
            ): Uri = Uri.EMPTY
        }
        val size = DpSize(width.dp, 276.dp)
        val widget = object : GlanceAppWidget() {
            override val previewSizeMode = SizeMode.Responsive(setOf(size))

            override suspend fun provideGlance(context: Context, id: GlanceId) = Unit

            override suspend fun providePreview(context: Context, widgetCategory: Int) {
                provideContent {
                    TodayTasksWidgetContent(tasks, emptyMap(), planLinks) { _, _ -> }
                }
            }
        }
        val remoteViews = widget.composeForPreview(context, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)
        val parent = FrameLayout(context)
        val view = remoteViews.apply(context, parent)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(276, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, 276)
        val texts = view.descendants().filterIsInstance<TextView>().filter { it.visibility == View.VISIBLE }
        val titles = texts.filter { it.text.toString().startsWith("할 일 ") }
        assertThat(titles.map { it.text.toString() }).containsExactlyElementsIn(tasks.take(expectedCount).map { it.title }).inOrder()
        texts.filter { it.text.isNotEmpty() }.forEach { text ->
            val bounds = android.graphics.Rect()
            assertThat(text.getGlobalVisibleRect(bounds)).isTrue()
            assertThat(bounds.height()).isEqualTo(text.height)
            assertThat(bounds.width()).isEqualTo(text.width)
            val textLayout = requireNotNull(text.layout)
            assertThat(textLayout.getLineBottom(textLayout.lineCount - 1))
                .isAtMost(text.height - text.compoundPaddingTop - text.compoundPaddingBottom)
            (0 until textLayout.lineCount).forEach { line ->
                assertThat(textLayout.getEllipsisCount(line)).isEqualTo(0)
            }
            assertThat(bounds.bottom).isAtMost(276)
            println("render width=$width text=${text.text} bounds=$bounds height=${text.height} lines=${textLayout.lineCount} lineBottom=${textLayout.getLineBottom(textLayout.lineCount - 1)}")
        }
        val suffix = if (empty) "-empty" else if (timedCount == 0) "-untimed" else ""
        val output = File("build/reports/widget-render-$width$suffix.png")
        requireNotNull(output.parentFile).mkdirs()
        val bitmap = Bitmap.createBitmap(width, 276, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("render width=$width visibleRows=${titles.size} screenshot=${output.absolutePath}")
    }

    private fun View.descendants(): List<View> =
        listOf(this) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).descendants() } else emptyList()
}
