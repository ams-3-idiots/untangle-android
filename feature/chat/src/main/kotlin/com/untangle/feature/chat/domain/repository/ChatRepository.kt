package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.SplitCandidate
import kotlinx.coroutines.flow.Flow

/**
 * The chat slice's first real data seam [#84]: persists committed cards as todos and reads the
 * Split context. The AI transcript stays a scripted mock (presentation), but 담기 now writes real
 * `TodoEntity` rows that surface on the home screen.
 *
 * Interface in `domain/repository/`, implementation in `data/repository/` (offline-first over the
 * Room [com.untangle.core.database.dao.TodoDao]); the Entity↔domain mapping (ACL) lives in the
 * implementation so no persistence type leaks past it. `internal` — the domain never escapes the
 * feature.
 */
internal interface ChatRepository {

    /** Active top-level todos (§5 (a) Split target candidates). ACL mapping of `observeActive()`. */
    fun observeSplitCandidates(): Flow<List<SplitCandidate>>

    /** The target todo's title by [id] (§5 (b) context card); `null` when the row doesn't exist. */
    suspend fun getSplitTargetTitle(id: Long): String?

    /**
     * Persist the checked confirmation cards as real todos. BrainDump / QuickAdd commit top-level
     * tasks ([parentId] == null); Split commits subtasks under [parentId] (list order = run order).
     * Every card is stored `importance = MEDIUM`, `status = ACTIVE`, `raw = [rawInput]`.
     */
    suspend fun commit(items: List<CommittedTask>, parentId: Long?, rawInput: String?)
}
