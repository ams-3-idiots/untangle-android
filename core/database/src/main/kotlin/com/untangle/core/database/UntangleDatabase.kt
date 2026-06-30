package com.untangle.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.untangle.core.database.dao.NoteDao
import com.untangle.core.database.model.NoteEntity

/**
 * The single Room database for the app. Future tickets add their tables to
 * [entities] and expose a matching DAO accessor here — the rest of the rails
 * (Hilt provisioning, repository wiring) stay the same.
 *
 * `internal`: only [com.untangle.core.database.di.DatabaseModule] constructs it.
 * Everything else depends on the DAO(s), never the database directly.
 */
@Database(
    entities = [
        NoteEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
internal abstract class UntangleDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao
}
