package com.untangle.feature.chat.domain.model

import com.untangle.core.common.model.Importance

/**
 * The domain input for one card the user commits ([담기]) to the todo list [#84].
 *
 * A deliberately narrow value — title + optional memo/estimate + importance (§0.4 수정 lets the user
 * edit all four in the card detail sheet, #84 연장) — so the presentation `SuggestionCard` (with its
 * transient UI ids, order, checked state) is never handed to the repository. `ChatViewModel` maps
 * the checked cards + their detail drafts to this before calling [ChatRepository.commit].
 * Feature-local, `internal`.
 */
internal data class CommittedTask(
    val title: String,
    val memo: String?,
    val importance: Importance,
    val estimatedMinutes: Int?,
)
