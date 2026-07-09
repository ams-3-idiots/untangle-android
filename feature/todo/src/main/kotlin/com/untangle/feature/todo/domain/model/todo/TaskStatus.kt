package com.untangle.feature.todo.domain.model.todo

/**
 * Lifecycle status of a todo (screen-flow-v1 §0.3, TEA-295; replaces the old `done` Boolean):
 *  - [ACTIVE]: shown in the "할 일" section (the working list),
 *  - [DONE]: shown in the collapsed "완료" section (unchecking restores it, REQ-TD-3),
 *  - [ARCHIVED]: shown in the collapsed "나중에" section (tapping restores it, REQ-ED-3).
 *
 * The enum **name** is the canonical persistence string (`"ACTIVE"`/`"DONE"`/`"ARCHIVED"`) that
 * `TodoEntity.status` stores; the `data/repository/` ACL round-trips with
 * `TaskStatus.valueOf(entity.status)` / `status.name`. Pure Kotlin — no persistence annotations.
 */
internal enum class TaskStatus { ACTIVE, DONE, ARCHIVED }
