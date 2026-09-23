package com.untangle.feature.widget.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.wrapContentHeight
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.untangle.feature.widget.R
import com.untangle.feature.widget.presentation.EmptyListContent
import com.untangle.feature.widget.presentation.WidgetColors
import com.untangle.feature.widget.presentation.WidgetLayout
import com.untangle.feature.widget.presentation.WidgetMetrics

/**
 * [WidgetTaskList] 자리에 대신 서는 빈 목록. 오늘 할 일을 다 끝낸 경우와 아무것도 적지 않은
 * 경우에 같은 화면을 쓴다 — 두 경우를 가르려면 그날 완료한 행을 함께 읽어야 하는데 위젯의 읽기
 * 계약은 남은 행만 싣는다.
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
}
