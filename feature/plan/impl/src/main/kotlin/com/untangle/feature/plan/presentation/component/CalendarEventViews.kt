package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

// 캘린더 일정의 모양은 Figma 화면이 없어 임시다.
private val EventBorderWidth = 1.5.dp

@Composable
private fun eventColor(color: Int?): Color = color?.let { Color(it) } ?: UntangleTheme.colors.label.alternative

@Composable
private fun eventTitle(title: String?): String = title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.plan_event_untitled)

@Composable
internal fun EventBlockCard(
    title: String?,
    color: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = UntangleTheme.shapes.xxs
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick)
            .background(UntangleTheme.colors.background.basic)
            .border(EventBorderWidth, eventColor(color), shape)
            .padding(horizontal = UntangleTheme.dimens.space2, vertical = UntangleTheme.dimens.space1),
    ) {
        EventMark(color)
        Text(
            text = eventTitle(title),
            style = UntangleTheme.typography.caption1,
            color = UntangleTheme.colors.label.strong,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun AllDayEventCard(
    event: PlanCalendarEvent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = UntangleTheme.shapes.xxs
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        modifier = modifier
            .fillMaxWidth()
            .height(AnytimeCardHeight)
            .clip(shape)
            .clickable(onClick = onClick)
            .background(UntangleTheme.colors.background.basic)
            .border(EventBorderWidth, eventColor(event.color), shape)
            .padding(horizontal = UntangleTheme.dimens.space3),
    ) {
        EventMark(event.color)
        Text(
            text = eventTitle(event.title),
            style = UntangleTheme.typography.caption1,
            color = UntangleTheme.colors.label.strong,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.plan_event_all_day),
            style = UntangleTheme.typography.caption2,
            color = UntangleTheme.colors.label.secondary,
        )
    }
}

@Composable
private fun EventMark(color: Int?) {
    Icon(
        imageVector = UntangleIcons.Calendar,
        contentDescription = stringResource(R.string.plan_event_cd_calendar),
        tint = eventColor(color),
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
