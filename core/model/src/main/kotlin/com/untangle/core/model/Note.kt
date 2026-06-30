package com.untangle.core.model

/**
 * Neutral sample domain model used to establish the offline-first data path
 * (Entity -> DAO -> Database -> Repository). This is scaffolding, NOT a real
 * product type — inbox/todo/chat domain models arrive in their own tickets.
 *
 * Pure Kotlin: no Room/Android annotations leak in here. core:database owns the
 * persistence shape ([com.untangle.core.database] NoteEntity) and core:data maps
 * between the two so this stays a clean domain model.
 */
data class Note(
    val id: Long = 0L,
    val content: String,
    val updatedAt: Long,
)
