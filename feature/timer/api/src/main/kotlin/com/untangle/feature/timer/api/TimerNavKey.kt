package com.untangle.feature.timer.api

import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import kotlinx.serialization.Serializable

/** [taskId]는 시간을 잴 할 일의 `tasks.id` — 할 일 없이 여는 경로는 이번 범위에 없다. */
@Serializable
data class TimerNavKey(
    val taskId: String,
) : NavKey

fun Navigator.navigateToTimer(taskId: String) = navigate(TimerNavKey(taskId))
