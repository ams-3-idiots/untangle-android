package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.clockRangeLabel
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.state.EventCardFailure
import com.untangle.feature.chat.presentation.contract.state.EventCardStatus
import com.untangle.feature.chat.presentation.contract.state.EventValuesUiState
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.util.plannedDateLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 일정 고치기·지우기 카드. 되돌리기·다시 보기·연필이 없다. [applying]은 이 카드를 지금 쓰고 있다는 뜻이다. */
@Composable
internal fun EventProposalCardView(
    card: MessageUiState.EventProposalCard,
    applying: Boolean,
    onDecide: (apply: Boolean) -> Unit,
) {
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.sm,
        contentPadding = PaddingValues(UntangleTheme.dimens.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3)) {
            Header(card.changes.title ?: card.seen.title.orEmpty())
            val lines = if (card.isDelete) {
                eventChangeLines(EventValuesUiState(), card.seen, withTitle = false)
            } else {
                eventChangeLines(card.seen, card.changes)
            }
            if (lines.isNotEmpty()) Column { lines.forEach { ChangeLineRow(it) } }
            Footer(card, applying, onDecide)
        }
    }
}

@Composable
private fun Header(title: String) {
    val colors = UntangleTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(colors.primary.lighter, UntangleTheme.shapes.sm),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = UntangleIcons.Calendar,
                contentDescription = null,
                tint = colors.primary.normal,
                modifier = Modifier.size(UntangleIconSize.small),
            )
        }
        Text(
            text = title,
            style = UntangleTheme.typography.body1,
            fontWeight = FontWeight.SemiBold,
            color = colors.label.normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** [to]에서 [from]과 다른 항목만 줄로 만든다. [to]의 null은 바꾸지 않는 항목이고, 비교는 빈 글과 null을 같게 본다. */
@Composable
internal fun eventChangeLines(from: EventValuesUiState, to: EventValuesUiState, withTitle: Boolean = true): List<ChangeLine> {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }
    val none = stringResource(R.string.chat_card_edit_date_none)
    val lines = mutableListOf<ChangeLine>()
    fun text(icon: ImageVector, label: Int, old: String?, new: String?) {
        if (new != null && new != old.orEmpty()) lines += ChangeLine(icon, label, new.ifEmpty { none })
    }
    if (withTitle) text(UntangleIcons.Memo, R.string.chat_proposal_line_title, from.title, to.title)
    val newStart = to.startMillis ?: from.startMillis
    val newEnd = to.endMillis ?: from.endMillis
    if ((to.startMillis != null || to.endMillis != null) && newStart != null && newEnd != null) {
        val zone = ZoneId.systemDefault()
        fun date(millis: Long?) = millis?.let { context.plannedDateLabel(Instant.ofEpochMilli(it).atZone(zone).toLocalDate(), today) }
        fun time(start: Long?, end: Long?) = if (start == null || end == null) {
            null
        } else {
            context.clockRangeLabel(
                Instant.ofEpochMilli(start).atZone(zone).toLocalTime(),
                Instant.ofEpochMilli(end).atZone(zone).toLocalTime(),
            )
        }
        text(UntangleIcons.Calendar, R.string.chat_proposal_line_date, date(from.startMillis), date(newStart))
        text(UntangleIcons.Time, R.string.chat_proposal_line_time, time(from.startMillis, from.endMillis), time(newStart, newEnd))
    }
    text(Icons.Rounded.Place, R.string.chat_event_line_location, from.location, to.location)
    text(UntangleIcons.Menu, R.string.chat_event_line_memo, from.description, to.description)
    return lines
}

@Composable
private fun Footer(card: MessageUiState.EventProposalCard, applying: Boolean, onDecide: (Boolean) -> Unit) {
    val colors = UntangleTheme.colors
    if (card.readOnly) {
        Notice(stringResource(R.string.chat_event_read_only))
        return
    }
    val status = card.status
    // 쓰는 중으로 저장됐는데 지금 쓰고 있지 않으면 쓰기 도중 앱이 닫힌 카드다.
    val unknown = status == EventCardStatus.APPLYING && !applying
    Row(
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        when {
            status == null -> {
                FooterButton(stringResource(R.string.chat_skip), colors.background.darkgray, colors.label.normal) {
                    onDecide(false)
                }
                if (card.isDelete) {
                    FooterButton(stringResource(R.string.chat_proposal_delete), colors.redVivid, colors.staticWhite) {
                        onDecide(true)
                    }
                } else {
                    FooterButton(stringResource(R.string.chat_event_apply), colors.primary.normal, colors.staticWhite) {
                        onDecide(true)
                    }
                }
            }
            status == EventCardStatus.FAILED || unknown -> {
                Text(
                    text = stringResource(if (unknown) R.string.chat_event_failure_unknown_result else card.failure.label()),
                    style = UntangleTheme.typography.caption1,
                    color = colors.label.alternative,
                    modifier = Modifier.weight(1f),
                )
                StateButton(stringResource(R.string.chat_event_retry)) { onDecide(true) }
            }
            else -> {
                val (icon, label) = when (status) {
                    EventCardStatus.APPLIED ->
                        Icons.Rounded.CheckCircle to if (card.isDelete) R.string.chat_proposal_deleted else R.string.chat_event_applied
                    EventCardStatus.SKIPPED -> Icons.Rounded.Cancel to R.string.chat_skipped
                    else -> null to R.string.chat_event_applying
                }
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (status == EventCardStatus.APPLIED) SavedGreen else colors.label.assistive,
                        modifier = Modifier.size(UntangleIconSize.small),
                    )
                }
                Text(
                    text = stringResource(label),
                    style = UntangleTheme.typography.caption1,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.label.alternative,
                )
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Notice(text: String) {
    Text(
        text = text,
        style = UntangleTheme.typography.caption1,
        color = UntangleTheme.colors.label.alternative,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun EventCardFailure?.label(): Int = when (this) {
    EventCardFailure.PERMISSION -> R.string.chat_event_failure_permission
    EventCardFailure.CALENDAR_MISSING -> R.string.chat_event_failure_calendar_missing
    EventCardFailure.EVENT_MISSING -> R.string.chat_event_failure_event_missing
    EventCardFailure.SYNC_OFF -> R.string.chat_event_failure_sync_off
    EventCardFailure.UNKNOWN, null -> R.string.chat_proposal_failed
}

@Preview(showBackground = true, widthDp = 320)
@Composable
private fun EventProposalCardPreview() {
    UntangleTheme {
        EventProposalCardView(
            card = MessageUiState.EventProposalCard(
                id = "proposal#1",
                proposalId = "1",
                proposalType = "update_event",
                eventId = 1,
                originalStartMillis = 0,
                seen = EventValuesUiState(0, 3_600_000, "Team sync"),
                changes = EventValuesUiState(startMillis = 7_200_000, endMillis = 10_800_000),
            ),
            applying = false,
            onDecide = {},
        )
    }
}
