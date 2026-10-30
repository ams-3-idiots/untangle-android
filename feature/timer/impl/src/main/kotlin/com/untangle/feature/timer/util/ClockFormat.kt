package com.untangle.feature.timer.util

import android.content.Context
import com.untangle.feature.timer.R

internal fun formatClock(context: Context, seconds: Long): String =
    context.getString(R.string.timer_remaining_format, seconds / 60, seconds % 60)
