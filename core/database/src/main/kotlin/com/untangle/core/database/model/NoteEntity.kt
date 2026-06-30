package com.untangle.core.database.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room persistence shape for the sample [com.untangle.core.model.Note].
 *
 * Public so the ACL/mapper in core:data can reference it; features must never see
 * this type (they go through core:data's repository). Establishes the Entity half
 * of the standard path Entity -> DAO -> Database -> Repository.
 */
@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val content: String,
    val updatedAt: Long,
)
