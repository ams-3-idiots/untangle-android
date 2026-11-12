package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.clockLabel
import com.untangle.core.ui.component.dateLabel
import com.untangle.feature.plan.R
import com.untangle.feature.plan.domain.model.PlanCalendarEvent

// 모양은 Figma 구글 캘린더 기기 연동 시안 T-1을 따른다. 캘린더 색 하나에서 배경·막대·글자 색을 섞어 만든다.
private val EventBarWidth = 4.dp
private val EventBarRadius = 2.dp
private val EventBlockShape = RoundedCornerShape(6.dp)
private val TimeGap = 2.dp
private val RepeatIconSize = 14.dp

// 제목과 시각 두 줄이 들어가는 높이(위 여백 8 + 18 + 2 + 16)보다 낮으면 제목만 가운데에 둔다.
private val TwoLineMinHeight = 44.dp

private class EventColors(val container: Color, val bar: Color, val title: Color, val time: Color)

@Composable
private fun eventColors(color: Int?): EventColors {
    val base = color?.let { Color(it) } ?: UntangleTheme.colors.label.alternative
    return EventColors(
        container = lerp(Color.White, base, 0.1f),
        bar = base,
        title = lerp(base, Color.Black, 0.6f),
        time = lerp(base, Color.Black, 0.36f),
    )
}

@Composable
private fun eventTitle(title: String?): String = title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.plan_event_untitled)

@Composable
private fun EventBar(color: Color) {
    Box(
        modifier = Modifier
            .padding(UntangleTheme.dimens.space1)
            .width(EventBarWidth)
            .fillMaxHeight()
            .clip(RoundedCornerShape(EventBarRadius))
            .background(color),
    )
}

@Composable
internal fun EventBlockCard(
    event: PlanCalendarEvent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = eventColors(event.color)
    val titleStyle = UntangleTheme.typography.subtitle2.copy(lineHeight = 18.sp)
    BoxWithConstraints(
        modifier = modifier
            .clip(EventBlockShape)
            .clickable(enabled = !event.isRetained, onClick = onClick)
            .background(colors.container),
    ) {
        val twoLines = maxHeight >= TwoLineMinHeight
        EventBar(colors.bar)
        Row(
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
            verticalAlignment = if (twoLines) Alignment.Top else Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(start = UntangleTheme.dimens.space4, end = UntangleTheme.dimens.space3)
                .then(
                    if (twoLines) {
                        Modifier.padding(top = UntangleTheme.dimens.space2)
                    } else {
                        Modifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true)
                    },
                ),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = eventTitle(event.title),
                    style = titleStyle,
                    color = colors.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (twoLines) {
                    Spacer(Modifier.height(TimeGap))
                    Text(
                        text = stringResource(
                            R.string.plan_event_range,
                            clockLabel(event.start.toLocalTime()),
                            clockLabel(event.end.toLocalTime()),
                        ),
                        style = UntangleTheme.typography.caption2.copy(lineHeight = 16.sp),
                        color = colors.time,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (event.isRecurring) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_plan_repeat),
                    contentDescription = stringResource(R.string.plan_event_cd_repeat),
                    tint = colors.time,
                    modifier = Modifier
                        .padding(top = if (twoLines) TimeGap else 0.dp)
                        .size(RepeatIconSize),
                )
            }
        }
    }
}

@Composable
internal fun AllDayEventCard(
    event: PlanCalendarEvent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = eventColors(event.color)
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .height(AnytimeCardHeight)
            .clip(UntangleTheme.shapes.xxs)
            .clickable(enabled = !event.isRetained, onClick = onClick)
            .background(colors.container),
    ) {
        EventBar(colors.bar)
        Row(
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = UntangleTheme.dimens.space4, end = UntangleTheme.dimens.space3),
        ) {
            Text(
                text = eventTitle(event.title),
                style = UntangleTheme.typography.caption1,
                color = colors.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (event.isRecurring) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_plan_repeat),
                    contentDescription = stringResource(R.string.plan_event_cd_repeat),
                    tint = colors.time,
                    modifier = Modifier.size(RepeatIconSize),
                )
            }
        }
    }
}

@Composable
private fun EventMark(color: Int?) {
    Icon(
        imageVector = UntangleIcons.Calendar,
        contentDescription = stringResource(R.string.plan_event_cd_calendar),
        tint = eventColors(color).bar,
        modifier = Modifier.size(UntangleTheme.dimens.space3),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EventSheet(
    event: PlanCalendarEvent,
    onOpenInCalendar: () -> Unit,
    onDismiss: () -> Unit,
) {
    UntangleBottomSheet(onDismissRequest = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
            EventMark(event.color)
            Text(
                text = eventTitle(event.title),
                style = UntangleTheme.typography.title3,
                color = UntangleTheme.colors.label.strong,
            )
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
            modifier = Modifier
                .padding(top = UntangleTheme.dimens.space4)
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            EventDetailRow(UntangleIcons.Time, eventTimeLabel(event))
            event.location?.takeIf { it.isNotBlank() }?.let { EventDetailRow(null, it) }
            event.description?.takeIf { it.isNotBlank() }?.let { EventDetailRow(UntangleIcons.Memo, it) }
        }
        Spacer(Modifier.height(UntangleTheme.dimens.space6))
        UntangleButton(
            text = stringResource(R.string.plan_event_open_in_calendar),
            onClick = onOpenInCalendar,
            style = UntangleButtonStyle.Outlined,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun EventDetailRow(icon: ImageVector?, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = UntangleTheme.colors.label.secondary, modifier = Modifier.size(UntangleIconSize.small))
        } else {
            Spacer(Modifier.size(UntangleIconSize.small))
        }
        Text(text = text, style = UntangleTheme.typography.body3, color = UntangleTheme.colors.label.neutral)
    }
}

// 종일 일정은 시각 대신 날짜를 보인다. 끝은 포함하지 않으므로 하루 앞이 마지막 날이다.
@Composable
private fun eventTimeLabel(event: PlanCalendarEvent): String {
    if (event.isAllDay) {
        val first = event.start.toLocalDate()
        val last = maxOf(first, event.end.toLocalDate().minusDays(1))
        val dates = if (first == last) dateLabel(first) else stringResource(R.string.plan_event_range, dateLabel(first), dateLabel(last))
        return stringResource(R.string.plan_event_all_day_on, dates)
    }
    val startDate = event.start.toLocalDate()
    val start = "${dateLabel(startDate)} ${clockLabel(event.start.toLocalTime())}"
    val end = if (event.end.toLocalDate() == startDate) {
        clockLabel(event.end.toLocalTime())
    } else {
        "${dateLabel(event.end.toLocalDate())} ${clockLabel(event.end.toLocalTime())}"
    }
    return stringResource(R.string.plan_event_range, start, end)
}
