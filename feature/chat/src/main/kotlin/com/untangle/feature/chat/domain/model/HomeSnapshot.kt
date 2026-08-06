package com.untangle.feature.chat.domain.model

internal data class HomeSnapshot(
    val activeTasks: List<SavedTodo>,
    val doneCount: Int,
) {
    val total: Int get() = activeTasks.size + doneCount
}
