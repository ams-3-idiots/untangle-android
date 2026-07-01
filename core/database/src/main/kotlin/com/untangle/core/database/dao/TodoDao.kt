package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.untangle.core.database.model.TodoEntity
import kotlinx.coroutines.flow.Flow

/**
 * Local datasource for todos. Follows the module's offline-first contract:
 *  - reads return reactive [Flow] (Room is the single source of truth),
 *  - writes are `suspend`.
 *
 * `observeAll` orders by `priority` then `id`: since priority is stored as
 * "P1".."P4", lexicographic order equals priority order, and `id` preserves
 * insertion order within a priority bucket.
 *
 * Public so it can be provided by Hilt and consumed by feature:todo's Repository,
 * which composes this DAO and maps Entity↔domain (ACL) in its own `data/` package.
 */
@Dao
interface TodoDao {

    @Query("SELECT * FROM todos ORDER BY priority, id")
    fun observeAll(): Flow<List<TodoEntity>>

    @Upsert
    suspend fun upsert(todo: TodoEntity): Long

    @Query("UPDATE todos SET done = :done WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean)

    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun deleteById(id: Long)
}
