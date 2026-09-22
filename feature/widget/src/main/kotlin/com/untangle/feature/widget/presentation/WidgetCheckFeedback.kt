package com.untangle.feature.widget.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal const val CHECK_FEEDBACK_MILLIS = 200L

/** Glance 세션 안에서 즉시 다시 그릴 체크 피드백. 완료 쓰기가 끝나면 해당 행의 상태만 치운다. */
internal class WidgetCheckFeedbackState {
    var taskIds by mutableStateOf<Set<String>>(emptySet())
        private set

    fun begin(taskId: String): Boolean {
        if (taskId in taskIds) return false
        taskIds += taskId
        return true
    }

    fun finish(taskId: String) {
        taskIds -= taskId
    }
}
