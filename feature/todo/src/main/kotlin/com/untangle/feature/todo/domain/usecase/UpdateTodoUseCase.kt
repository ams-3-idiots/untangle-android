package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Applies an edit-sheet field change immediately (§4-B follow-up — 즉시 반영, the §2 zero-latency
 * grammar): partial update of title / memo / importance / estimatedMinutes only. `status`,
 * `sourceExcerpt` and `parentId` are preserved by the repository seam — an edit never touches
 * lifecycle state or the non-destructive AI original.
 *
 * Feature rules kept here (out of the repository): the title is trimmed and a blank title is
 * **not** persisted (a todo keeps its last real name while the user clears the field mid-edit);
 * a blank memo normalises to `null` (no empty-string memos in storage).
 */
internal class UpdateTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(
        id: String,
        title: String,
        memo: String?,
        importance: Importance,
        estimatedMinutes: Int?,
    ) {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return
        repository.updateDetails(
            id = id,
            title = trimmedTitle,
            memo = memo?.trim()?.takeIf(String::isNotEmpty),
            importance = importance,
            estimatedMinutes = estimatedMinutes,
        )
    }
}
