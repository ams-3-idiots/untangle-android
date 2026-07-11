package com.untangle.feature.chat.data.repository

import com.untangle.core.common.model.TaskStatus
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.chat.data.mapper.toCode
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.repository.ChatRepository
import java.util.UUID
import javax.inject.Inject

/**
 * Offline-first [ChatRepository] backed by the Room [TaskDao] (single source of truth), mirroring
 * feature:todo's `TodoRepositoryImpl` structure [#84] on the mobile-agreed `tasks` schema (#95).
 * The [TaskDao] is injected from the Hilt graph provided by core:database; this feature declares
 * `implementation(projects.core.database)` per the module-dependency-contract (features may depend
 * on core:database directly, and only when actually used).
 *
 * This is the chat slice's ACL boundary: the Entity↔domain mapping ([CommittedTask]→[TaskEntity] on
 * write) is confined here, so `TaskEntity` never leaks past `data/repository/`; the column↔domain
 * code mappers live in `data/mapper/TaskMapper.kt`. Per the #95 contract the consuming feature owns
 * **UUID id generation** and **`sort_order` slot claiming** on every insert; the pinned **UTC
 * ISO-8601-ms timestamp stamping** now uses the shared core:common [utcNowIsoMillis] (the per-feature
 * copy was deduplicated in #108).
 */
internal class ChatRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
) : ChatRepository {

    override suspend fun getSplitTargetTitle(id: String): String? = dao.getTask(id)?.title

    override suspend fun addSplitTarget(title: String): String {
        // Write-first Split (§5 · #117): the user typed the task to split (chip entry), so persist
        // it as a new active top-level todo — it becomes the Split target the subtasks are filed
        // under. TODO(real AI): send to split endpoint — for now the scripted schedule question /
        // step cards are the mock server response, so there is no remote call here.
        val id = UUID.randomUUID().toString()
        val now = utcNowIsoMillis()
        dao.upsert(
            TaskEntity(
                id = id,
                title = title,
                memo = null,
                importance = null,
                estimatedMinutes = null,
                sourceExcerpt = null,
                status = TaskStatus.ACTIVE.toCode(),
                parentId = null,
                sortOrder = dao.nextSortOrder(null),
                createdAt = now,
                updatedAt = now,
            ),
        )
        return id
    }

    override suspend fun commit(items: List<CommittedTask>, parentId: String?, rawInput: String?) {
        // One gap slot for the batch head, then +1024 per item: list order (= run order) is
        // carried by sort_order — the old reliance on ascending autoincrement rowids is retired
        // (#95: UUID PKs have no meaningful order). BrainDump/QuickAdd → top-level (parentId
        // null), Split → children under [parentId]. importance/memo come from the card's detail
        // draft (§0.4 수정, #84 연장; stored as the integer code / plain text), ACTIVE (lowercase
        // canonical) so it lands in the home "할 일" section, sourceExcerpt=[rawInput] (the
        // non-destructive original, REQ-AI-0b — the old `raw` column renamed).
        val baseSortOrder = dao.nextSortOrder(parentId)
        val now = utcNowIsoMillis()
        items.forEachIndexed { index, item ->
            dao.upsert(
                TaskEntity(
                    id = UUID.randomUUID().toString(),
                    title = item.title,
                    memo = item.memo,
                    importance = item.importance.toCode(),
                    estimatedMinutes = item.estimatedMinutes,
                    sourceExcerpt = rawInput,
                    status = TaskStatus.ACTIVE.toCode(),
                    parentId = parentId,
                    sortOrder = baseSortOrder + index * SORT_ORDER_GAP,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
    }

    private companion object {
        /** Sibling gap between consecutive committed cards — the schema-wide 1024 gap (#95). */
        const val SORT_ORDER_GAP = 1024L
    }
}
