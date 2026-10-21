package com.untangle.feature.plan.presentation.util

import kotlin.math.ceil
import kotlin.math.floor

internal const val HOUR_HEIGHT_DP = 96f
internal const val BLOCK_INSET_DP = 1f
internal const val COLUMN_GAP_DP = 4f
internal const val META_MIN_HEIGHT_DP = 50f

internal fun minutesToDp(minutes: Int): Float = minutes * HOUR_HEIGHT_DP / 60f

internal fun dpToMinutes(dp: Float): Float = dp * 60f / HOUR_HEIGHT_DP

internal fun blockTopDp(startMinute: Int): Float = minutesToDp(startMinute) + BLOCK_INSET_DP

internal fun blockHeightDp(lengthMinutes: Int): Float =
    (minutesToDp(lengthMinutes) - 2 * BLOCK_INSET_DP).coerceAtLeast(0f)

internal fun showsSubtaskMeta(heightDp: Float): Boolean = heightDp >= META_MIN_HEIGHT_DP

internal fun visibleHourMarks(scrollDp: Float, viewportDp: Float, paddingDp: Float): IntRange {
    val first = floor((scrollDp - paddingDp) / HOUR_HEIGHT_DP).toInt() - 1
    val last = ceil((scrollDp + viewportDp - paddingDp) / HOUR_HEIGHT_DP).toInt() + 1
    return first.coerceIn(0, MINUTES_PER_DAY / 60)..last.coerceIn(0, MINUTES_PER_DAY / 60)
}
