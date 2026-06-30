package com.untangle.core.data.repository

import com.untangle.core.data.model.asDomainModel
import com.untangle.core.data.model.asEntity
import com.untangle.core.database.dao.NoteDao
import com.untangle.core.model.Note
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Offline-first [NoteRepository]: Room is the single source of truth.
 *
 * Reads stream straight from the DAO [Flow] (mapped Entity -> domain). Writes
 * commit to the local DB immediately so the UI never blocks on the network.
 *
 * Remote sync is intentionally a SEAM only here — see the TODOs below. core:network
 * (TEA-236) will provide an `UntangleNetworkDataSource`; this repository will then
 * enqueue best-effort sync after each local commit, with DTO<->domain mapping done
 * in the data layer's ACL. core:data must NOT block local writes on remote calls.
 */
internal class OfflineFirstNoteRepository @Inject constructor(
    private val noteDao: NoteDao,
) : NoteRepository {

    override fun observeNotes(): Flow<List<Note>> =
        noteDao.observeNotes().map { entities -> entities.map { it.asDomainModel() } }

    override fun observeNote(id: Long): Flow<Note?> =
        noteDao.observeNote(id).map { it?.asDomainModel() }

    override suspend fun upsertNote(note: Note): Long {
        // Offline-first: commit to the local SSOT (Room) first.
        val id = noteDao.upsert(note.asEntity())
        // TODO(TEA-236): enqueue best-effort remote sync via core:network here.
        //  Local commit is the source of truth and must not be blocked by it.
        return id
    }

    override suspend fun deleteNote(id: Long) {
        noteDao.deleteById(id)
        // TODO(TEA-236): enqueue best-effort remote delete sync (see above).
    }
}
