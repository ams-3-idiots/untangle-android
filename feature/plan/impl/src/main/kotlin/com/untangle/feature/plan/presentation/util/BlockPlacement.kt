package com.untangle.feature.plan.presentation.util

import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import com.untangle.feature.plan.domain.model.PlanTask
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.max
import kotlin.math.min

internal const val MINUTES_PER_DAY = 1440

// ponytail: 길이가 0인 일정은 누를 수 있게 15분 높이로 그린다. 겹침 판정도 이 길이로 한다.
private const val MIN_EVENT_MINUTES = 15

internal sealed interface TimelineItem {
    val key: String

    // 칸 순서 값. 할 일은 끌어 놓은 시각(없으면 만든 시각), 캘린더 일정은 시작 시각이다. 둘 다 고정 폭 UTC ISO라 사전순이 시간순이다.
    val orderStamp: String

    data class Task(val task: PlanTask) : TimelineItem {
        override val key: String get() = "task:${task.id}"
        override val orderStamp: String get() = task.droppedAt ?: task.createdAt
    }

    data class Event(val event: PlanCalendarEvent) : TimelineItem {
        override val key: String get() = event.key
        override val orderStamp: String get() = Instant.ofEpochMilli(event.beginMillis).toUtcIsoMillis()
    }
}

internal data class BlockPlacement(
    val item: TimelineItem,
    val startMinute: Int,
    val endMinute: Int,
    val column: Int,
    val columnCount: Int,
)

private class Piece(val item: TimelineItem, val start: Int, val end: Int) {
    fun overlaps(other: Piece): Boolean = start < other.end && other.start < end
}

internal val timelineOrder: Comparator<TimelineItem> = compareBy({ it.orderStamp }, { it.key })

internal fun placeBlocks(
    day: LocalDate,
    tasks: List<PlanTask>,
    events: List<PlanCalendarEvent> = emptyList(),
    order: Comparator<TimelineItem> = timelineOrder,
): List<BlockPlacement> =
    (tasks.map(TimelineItem::Task) + events.map(TimelineItem::Event))
        .mapNotNull { it.pieceOn(day) }
        .sortedWith(compareBy<Piece> { it.start }.thenBy(order) { it.item })
        .groupOverlapping()
        .flatMap { it.assignColumns(order) }
        .sortedWith(compareBy<BlockPlacement> { it.startMinute }.thenBy { it.column }.thenBy { it.item.key })

internal fun PlanTask.isPlacedOn(day: LocalDate): Boolean = TimelineItem.Task(this).pieceOn(day) != null

internal fun PlanCalendarEvent.isAllDayOn(day: LocalDate): Boolean =
    isAllDay && start.toLocalDate() <= day && (day < end.toLocalDate() || start == end && start.toLocalDate() == day)

private fun TimelineItem.pieceOn(day: LocalDate): Piece? = when (this) {
    is TimelineItem.Task -> task.pieceOn(day, this)
    is TimelineItem.Event -> event.pieceOn(day, this)
}

private fun PlanTask.pieceOn(day: LocalDate, item: TimelineItem): Piece? {
    val start = startTime?.let { it.hour * 60 + it.minute } ?: return null
    val end = start + blockMinutes(estimatedMinutes, subtaskMinutesSum)
    return when (plannedFor) {
        day -> Piece(item, start, min(end, MINUTES_PER_DAY))
        day.minusDays(1) ->
            if (end > MINUTES_PER_DAY) Piece(item, 0, min(end - MINUTES_PER_DAY, MINUTES_PER_DAY)) else null
        else -> null
    }
}

private fun PlanCalendarEvent.pieceOn(day: LocalDate, item: TimelineItem): Piece? {
    if (isAllDay) return null
    val dayStart = day.atStartOfDay()
    val shownEnd = maxOf(end, start.plusMinutes(MIN_EVENT_MINUTES.toLong()))
    if (start >= dayStart.plusDays(1) || shownEnd <= dayStart) return null
    val startMinute = if (start < dayStart) 0 else minuteOf(dayStart, start)
    val endMinute = min(minuteOf(dayStart, shownEnd), MINUTES_PER_DAY)
    return Piece(item, startMinute, endMinute)
}

private fun minuteOf(dayStart: LocalDateTime, time: LocalDateTime): Int = Duration.between(dayStart, time).toMinutes().toInt()

private fun List<Piece>.groupOverlapping(): List<List<Piece>> {
    val groups = mutableListOf<MutableList<Piece>>()
    var groupEnd = 0
    for (piece in this) {
        if (piece.start < groupEnd) {
            groups.last() += piece
            groupEnd = max(groupEnd, piece.end)
        } else {
            groups += mutableListOf(piece)
            groupEnd = piece.end
        }
    }
    return groups
}

private fun List<Piece>.assignColumns(order: Comparator<TimelineItem>): List<BlockPlacement> {
    val columns = mutableListOf<MutableList<Piece>>()
    val columnOf = sortedWith(compareBy(order) { it.item }).map { piece ->
        var column = columns.indexOfFirst { placed -> placed.none { it.overlaps(piece) } }
        if (column < 0) {
            column = columns.size
            columns += mutableListOf<Piece>()
        }
        columns[column] += piece
        piece to column
    }
    return columnOf.map { (piece, column) ->
        BlockPlacement(piece.item, piece.start, piece.end, column, columns.size)
    }
}
