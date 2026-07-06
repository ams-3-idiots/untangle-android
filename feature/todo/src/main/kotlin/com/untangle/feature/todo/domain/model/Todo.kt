package com.untangle.feature.todo.domain.model

/**
 * A single actionable item on the "오늘"(Today) screen.
 *
 * Pure domain value object — no Android/Room/serialization annotations. core:database
 * owns the persistence entity (`TodoEntity`) and this feature's `data/repository/` layer maps
 * `TodoEntity` <-> [Todo].
 *
 * @param id stable identity; `0L` means "not yet persisted" (Room auto-generates on insert).
 * @param title user-facing task text.
 * @param priority which of the four Today sections this belongs to.
 * @param done whether it is checked off (renders line-through + muted).
 */
internal data class Todo(
    val id: Long = 0L,
    val title: String,
    val priority: Priority,
    val done: Boolean = false,
)
