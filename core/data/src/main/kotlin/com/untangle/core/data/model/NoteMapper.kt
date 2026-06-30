package com.untangle.core.data.model

import com.untangle.core.database.model.NoteEntity
import com.untangle.core.model.Note

/**
 * Anti-corruption layer (ACL) between the Room persistence shape ([NoteEntity])
 * and the pure domain model ([Note]). Keeping the mapping here means the repository
 * exposes domain models only — features never see Room types — and any persistence
 * shape change is absorbed in one place.
 */
internal fun NoteEntity.asDomainModel(): Note = Note(
    id = id,
    content = content,
    updatedAt = updatedAt,
)

internal fun Note.asEntity(): NoteEntity = NoteEntity(
    id = id,
    content = content,
    updatedAt = updatedAt,
)
