package com.untangle.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.untangle.core.database.dao.NoteDao
import com.untangle.core.database.dao.TodoDao
import com.untangle.core.database.model.NoteEntity
import com.untangle.core.database.model.TodoEntity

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
 */
@Database(
    entities = [
        NoteEntity::class,
        TodoEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
internal abstract class UntangleDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao
    abstract fun todoDao(): TodoDao
}
