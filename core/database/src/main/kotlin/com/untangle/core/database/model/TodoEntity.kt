package com.untangle.core.database.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room persistence shape for a todo (the "홈/오늘" screen's unit of work).
 *
 * Enum-valued columns are stored as plain [String]s holding the enum `name`, so
 * this module has no dependency on any domain enum — the String↔enum mapping
 * (ACL) lives in the consuming feature's `data/repository/` (feature:todo):
 *  - [importance]: `"HIGH"` | `"MEDIUM"` | `"LOW"` (replaces the old P1..P4 `priority`).
 *    NOTE: lexicographic order does NOT match importance order here, so the DAO's
 *    home query sorts via an explicit `CASE` — see [com.untangle.core.database.dao.TodoDao].
 *  - [status]: `"ACTIVE"` | `"DONE"` | `"ARCHIVED"` (replaces the old `done` Boolean).
 *    These canonical string values must mirror the feature's enum `name`s.
 *
 * Parent/child is a single level (REQ, §0.3): a child row carries [parentId] pointing
 * at its parent's [id]; parents have `parentId == null`. There is no FK constraint
 * (demo stage, destructive fallback) — the app manages the relation via queries; an
 * index on [parentId] keeps the subtask-aggregation query cheap.
 *
 * No date/time/recurrence columns and no icon/tint columns by design (§0.3 / spec §1):
 * card decoration is derived in presentation from [id], not persisted.
 *
 * Public so the ACL/mapper in feature:todo's `data/` package can reference it;
 * features never see the Database/DAO wiring, only this Entity + the DAO.
 */
@Entity(
    tableName = "todos",
    indices = [Index(value = ["parentId"])],
)
data class TodoEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    /** Enum `name` of importance: "HIGH" | "MEDIUM" | "LOW". */
    val importance: String,
    /** Enum `name` of status: "ACTIVE" | "DONE" | "ARCHIVED". */
    val status: String,
    /** AI-suggested or manually-entered estimate, in minutes; null when unset. */
    val estimatedMinutes: Int? = null,
    /** Non-destructive original input text when created via AI (REQ-AI-0b); null otherwise. */
    val raw: String? = null,
    /** Parent row [id] for a subtask (1 level deep); null for a top-level task. */
    val parentId: Long? = null,
    /** Free-form note (§0.3); null when unset. */
    val memo: String? = null,
)
