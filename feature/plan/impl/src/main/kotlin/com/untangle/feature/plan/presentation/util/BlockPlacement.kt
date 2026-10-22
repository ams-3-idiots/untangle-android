package com.untangle.feature.plan.presentation.util

import com.untangle.feature.plan.domain.model.PlanTask
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min

internal const val MINUTES_PER_DAY = 1440

internal data class BlockPlacement(
    val task: PlanTask,
    val startMinute: Int,
    val endMinute: Int,
    val column: Int,
    val columnCount: Int,
)

private class Piece(val task: PlanTask, val start: Int, val end: Int) {
    fun overlaps(other: Piece): Boolean = start < other.end && other.start < end
}

internal val dropOrder: Comparator<PlanTask> = compareBy({ it.droppedAt ?: it.createdAt }, { it.id })

internal fun placeBlocks(
    day: LocalDate,
    tasks: List<PlanTask>,
    order: Comparator<PlanTask> = dropOrder,
): List<BlockPlacement> =
    tasks.mapNotNull { it.pieceOn(day) }
        .sortedWith(compareBy<Piece> { it.start }.thenBy(order) { it.task })
        .groupOverlapping()
        .flatMap { it.assignColumns(order) }
        .sortedWith(compareBy<BlockPlacement> { it.startMinute }.thenBy { it.column }.thenBy { it.task.id })

internal fun PlanTask.isPlacedOn(day: LocalDate): Boolean = pieceOn(day) != null

private fun PlanTask.pieceOn(day: LocalDate): Piece? {
    val start = startTime?.let { it.hour * 60 + it.minute } ?: return null
    val end = start + blockMinutes(estimatedMinutes, subtaskMinutesSum)
    return when (plannedFor) {
        day -> Piece(this, start, min(end, MINUTES_PER_DAY))
        day.minusDays(1) ->
            if (end > MINUTES_PER_DAY) Piece(this, 0, min(end - MINUTES_PER_DAY, MINUTES_PER_DAY)) else null
        else -> null
    }
}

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

private fun List<Piece>.assignColumns(order: Comparator<PlanTask>): List<BlockPlacement> {
    val columns = mutableListOf<MutableList<Piece>>()
    val columnOf = sortedWith(compareBy(order) { it.task }).map { piece ->
        var column = columns.indexOfFirst { placed -> placed.none { it.overlaps(piece) } }
        if (column < 0) {
            column = columns.size
            columns += mutableListOf<Piece>()
        }
        columns[column] += piece
        piece to column
    }
    return columnOf.map { (piece, column) ->
        BlockPlacement(piece.task, piece.start, piece.end, column, columns.size)
    }
}
