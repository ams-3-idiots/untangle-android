package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.SplitCandidate
import kotlinx.coroutines.flow.Flow

/**
 * The chat slice's first real data seam [#84]: persists committed cards as todos and reads the
 * Split context. The AI transcript stays a scripted mock (presentation), but 담기 now writes real
 * `TaskEntity` rows (the mobile-agreed `tasks` schema, #95) that surface on the home screen.
 *
 * Interface in `domain/repository/`, implementation in `data/repository/` (offline-first over the
 * Room [com.untangle.core.database.dao.TaskDao]); the Entity↔domain mapping (ACL) — plus UUID id
 * generation, timestamp stamping and `sort_order` slot claiming (#95) — lives in the
 * implementation so no persistence type leaks past it. `internal` — the domain never escapes the
 * feature.
 */
internal interface ChatRepository {

    /** Active top-level todos (§5 (a) Split target candidates). ACL mapping of `observeActive()`. */
    fun observeSplitCandidates(): Flow<List<SplitCandidate>>

    /**
     * The target todo's title by [id] (the task's UUID string — §5 (b) context card); `null` when
     * the row doesn't exist.
     */
    suspend fun getSplitTargetTitle(id: String): String?

    /**
     * Persist the checked confirmation cards as real todos. BrainDump / QuickAdd commit top-level
     * tasks ([parentId] == null); Split commits subtasks under [parentId]. List order = run order,
     * carried by gap-allocated `sort_order` slots (#95 — UUID ids have no meaningful order). Every
     * card is stored `status = ACTIVE` with `sourceExcerpt = [rawInput]` (the non-destructive
     * original, REQ-AI-0b); title/memo/importance/estimate come from the card's detail draft.
     */
    suspend fun commit(items: List<CommittedTask>, parentId: String?, rawInput: String?)
}
