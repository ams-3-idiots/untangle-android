package com.untangle.feature.chat.domain.model

import com.untangle.core.network.error.HttpErrorType

/**
 * The chat slice's feature-owned [HttpErrorType] enum [#120] — the server error keys the AI
 * co-planning calls react to explicitly. `data/repository/`'s single `runCatching` translation point
 * matches an [com.untangle.core.network.error.HttpResponseException]'s error body against these
 * (`matchErrorTypeOrNull<ChatErrorType>()`) and, when it matches, maps to the corresponding
 * [ChatError]; when it doesn't, it falls back to the raw HTTP code. There is no shared error enum —
 * only the [HttpErrorType] seam is shared (core:network), the entries are feature-owned with the
 * `api.<feature>.<reason>` key convention. Feature-local, `internal`.
 */
internal enum class ChatErrorType(
    override val type: String,
    override val errorMsg: String,
    override val isHandledOnDomain: Boolean,
) : HttpErrorType {
    QUOTA("api.chat.quota", "AI quota exceeded", true),
    UPSTREAM("api.chat.upstream", "LLM upstream unavailable", true),
    VALIDATION("api.chat.validation", "request validation failed", true),
    SESSION("api.chat.session", "session not found", true),
}
