package com.untangle.feature.chat.domain.model

/**
 * The domain input for one card the user commits ([담기]) to the todo list [#84].
 *
 * A deliberately narrow value — title + optional estimate only (§0.5 AI fills those two, no
 * date/time) — so the presentation `SuggestionCard` (with its transient UI ids, order, checked
 * state) is never handed to the repository. `ChatViewModel` maps the checked cards to this before
 * calling [ChatRepository.commit]. Feature-local, `internal`.
 */
internal data class CommittedTask(
    val title: String,
    val estimatedMinutes: Int?,
)
