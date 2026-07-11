package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.CommittedTask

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

    /**
     * The target todo's title by [id] (the task's UUID string — §5 (b) context card); `null` when
     * the row doesn't exist.
     */
    suspend fun getSplitTargetTitle(id: String): String?

    /**
     * Write-first Split (§5 · #117): the user typed the task they want to split (chip entry), so
     * persist it as a **new active top-level todo** and return its generated UUID id. That id becomes
     * the Split target ([parentId] for the committed subtasks). The "send to server" is mock — the
     * scripted schedule question / step cards are the mock AI response, so there is no remote call.
     */
    suspend fun addSplitTarget(title: String): String

    /**
     * Persist the checked confirmation cards as real todos. BrainDump / QuickAdd commit top-level
     * tasks ([parentId] == null); Split commits subtasks under [parentId]. List order = run order,
     * carried by gap-allocated `sort_order` slots (#95 — UUID ids have no meaningful order). Every
     * card is stored `status = ACTIVE` with `sourceExcerpt = [rawInput]` (the non-destructive
     * original, REQ-AI-0b); title/memo/importance/estimate come from the card's detail draft.
     */
    suspend fun commit(items: List<CommittedTask>, parentId: String?, rawInput: String?)
}
