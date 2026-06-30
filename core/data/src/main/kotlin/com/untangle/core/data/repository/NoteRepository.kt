package com.untangle.core.data.repository

import com.untangle.core.model.Note
import kotlinx.coroutines.flow.Flow

/**
 * Public data API (the "common API") for [Note]s.
 *
 * Features depend on THIS only — never on core:database / core:datastore /
 * core:network directly (see module-dependency-contract). It is the single seam
 * for persistence (and, later, remote sync).
 *
 * Offline-first contract:
 *  - reads return reactive [Flow]s backed by Room, the single source of truth;
 *  - writes commit to the local store first and return immediately.
 *
 * This is the sample repository that establishes the shape; feature tickets add
 * their own repositories on the same rails.
 */
interface NoteRepository {

    fun observeNotes(): Flow<List<Note>>

    fun observeNote(id: Long): Flow<Note?>

    /** Inserts or updates a note locally and returns its row id. */
    suspend fun upsertNote(note: Note): Long

    suspend fun deleteNote(id: Long)
}
