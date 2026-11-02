package com.untangle.feature.widget.presentation.component

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.wrapContentHeight
import androidx.glance.text.Text
import com.untangle.core.designsystem.R as DesignSystemR
import com.untangle.feature.widget.R
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.presentation.designsystem.WidgetColors
import com.untangle.feature.widget.presentation.designsystem.WidgetTypography
import com.untangle.feature.widget.presentation.util.EmptyListContent
import com.untangle.feature.widget.presentation.util.WIDGET_SPACE1
import com.untangle.feature.widget.presentation.util.WidgetLayout
import com.untangle.feature.widget.presentation.util.WidgetMetrics
import com.untangle.feature.widget.presentation.util.checkGlyphFraction
import com.untangle.feature.widget.presentation.util.openApp

internal val WIDGET_CORNER_RADIUS = 25.dp

/** `+` 는 기본 상태와 빈 상태 모두에 둔다 — 할 일이 없을 때야말로 추가 진입이 필요하다. */
@Composable
internal fun WidgetAddButton(compact: Boolean, link: Uri) {
    val diameter = if (compact) 28.dp else 32.dp
    Box(
        modifier = GlanceModifier
            .size(diameter)
            .background(WidgetColors.addButton)
            .cornerRadius(diameter / 2)
            .clickable(openApp(link)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(DesignSystemR.drawable.ic_untangle_plus),
            contentDescription = LocalContext.current.getString(R.string.widget_cd_add),
            colorFilter = ColorFilter.tint(WidgetColors.onAddButton),
            modifier = GlanceModifier.size(if (compact) 15.dp else 17.dp),
        )
    }
}

/** 체크와 제목 동작 영역을 분리하고, 접근성 라벨에는 대상 제목을 포함한다. */
@Composable
internal fun WidgetCheckbox(task: WidgetTask, size: Dp, checkFrame: Int?, onClick: () -> Unit) {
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
 * 목록 자리에 대신 서는 빈 목록. 할 일을 다 끝낸 경우와 아무것도 적지 않은 경우에 같은 화면을
 * 쓴다 — 두 경우를 가르려면 완료한 행을 함께 읽어야 하는데 위젯의 읽기 계약은 남은 행만 싣는다.
 */
@Composable
internal fun WidgetEmptyList(layout: WidgetLayout, metrics: WidgetMetrics, listHeight: Dp) {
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
                style = WidgetTypography.compactEmptyTitle,
            )
        } else {
            Column(
                modifier = GlanceModifier.wrapContentHeight(),
                horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
            ) {
                Text(
                    text = context.getString(R.string.widget_empty_title),
                    style = WidgetTypography.wideEmptyTitle,
                )
                if (content != EmptyListContent.TitleOnly) {
                    Spacer(GlanceModifier.height(WIDGET_SPACE1))
                    Text(
                        text = context.getString(R.string.widget_empty_message),
                        maxLines = 2,
                        style = WidgetTypography.emptyMessage,
                    )
                }
            }
        }
    }
}
