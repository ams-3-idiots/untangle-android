package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import com.untangle.core.database.model.NoteEntity
import kotlinx.coroutines.flow.Flow

/**
 * Sample DAO that establishes the offline-first DAO pattern every future table
 * follows:
 *  - reads return reactive [Flow] (Room is the single source of truth),
 *  - writes are `suspend` upsert/delete.
 *
 * Public so it can be provided by Hilt and consumed by core:data.
 */
@Dao
interface NoteDao {

    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    fun observeNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id")
    fun observeNote(id: Long): Flow<NoteEntity?>

    @Upsert
    suspend fun upsert(note: NoteEntity): Long

    @Delete
    suspend fun delete(note: NoteEntity)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: Long)
}
