package com.untangle.core.database.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room persistence shape for a todo (the "오늘" screen's unit of work).
 *
 * `priority` is stored as a String whose value is a [com.untangle.core.model.Priority]
 * enum `name` ("P1"|"P2"|"P3"|"P4"). Keeping it a plain String means this module has
 * no dependency on the domain enum: the String↔Priority mapping lives in the
 * consuming feature's `data/` ACL (feature:todo). String order also happens to match
 * priority order (P1 < P2 < P3 < P4), so `ORDER BY priority` sorts correctly.
 *
 * Public so the ACL/mapper in feature:todo's `data/` package can reference it;
 * features never see the Database/DAO wiring, only this Entity + the DAO.
 */
@Entity(tableName = "todos")
data class TodoEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val priority: String,
    val done: Boolean,
)
