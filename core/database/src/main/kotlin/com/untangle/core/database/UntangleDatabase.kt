package com.untangle.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.untangle.core.database.dao.NoteDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.NoteEntity
import com.untangle.core.database.model.TaskEntity

/**
 * The single Room database for the app. Each ticket adds its table(s) to
 * [entities] and a matching DAO accessor here — the rest of the rails (Hilt
 * provisioning, seeding, repository wiring) stay the same.
 *
 * `internal`: only [com.untangle.core.database.di.DatabaseModule] constructs it.
 * Everything else depends on the DAO(s), never the database directly.
 *
 * Schema history:
 *  - v1: notes
 *  - v2: + todos (TEA-246). Dev stage → destructive fallback (see DatabaseModule),
 *        so no hand-written Migration; KSP regenerates the exported schema.
 *  - v3: todos reshaped (TEA-295) — priority(P1..P4)→importance(HIGH/MEDIUM/LOW),
 *        done(Boolean)→status(ACTIVE/DONE/ARCHIVED), + estimatedMinutes/raw/parentId/memo
 *        (+ index on parentId).
 *  - v4: todos → **tasks** (issue #95) — the mobile-wide (Android·iOS) agreed DDL:
 *        UUID TEXT PK, soft delete (`deleted_at`, hard DELETE forbidden), sibling
 *        `sort_order` gap ordering, due/reminder columns (`due_date`/`due_time`/
 *        `reminder_minutes_before`), lifecycle timestamps (`created_at`/`updated_at`/
 *        `edited_at`), `source_excerpt`(구 raw)·`source_session_id`, lowercase status
 *        + integer importance, FK `parent_id`→`id` + indices (parent_id, status).
 *        Still demo stage → destructive fallback wipes & re-seeds.
 */
@Database(
    entities = [
        NoteEntity::class,
        TaskEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
internal abstract class UntangleDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao
    abstract fun taskDao(): TaskDao
}
