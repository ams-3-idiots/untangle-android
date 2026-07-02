package com.untangle.feature.todo.domain.model

import com.untangle.core.network.error.HttpErrorType

/**
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정.
 *
 * This feature's [HttpErrorType] implementation — the **worked example** of the
 * feature-owned error-key mechanism (there is deliberately no shared error enum in
 * `:core:network`; only the [HttpErrorType] seam is shared).
 *
 * ### How matching works
 * When the server rejects a request with a non-2xx response, `checkResponse`
 * (core:network) throws `HttpResponseException` carrying the **raw error body** as
 * `cause?.message`. Inside the Repository's single translation point (`runCatching`
 * fold in `OfflineFirstTodoRepository`), `matchErrorTypeOrNull<TodoErrorType>()`
 * compares that raw body **for exact equality** against each entry's [type] key
 * (convention: `api.<feature>.<reason>`), considering only entries with
 * [isHandledOnDomain] = true. A match means "this feature reacts to this specific
 * server error"; `null` means it falls through to the generic rawCode branches
 * (401/5xx/...).
 *
 * ### Current entries
 * The real backend does not exist yet, so no real error keys exist either — a single
 * placeholder documents the mechanism. When the server contract lands, replace it with
 * real keys (e.g. `api.todo.duplicate`) and give each a dedicated [SyncError] reaction.
 *
 * Rehearsal: register a debug `MockFixture` for `GET /todos` with `statusCode = 422`
 * and `bodyJson = "api.todo.unknown"` — the match branch lights up in the
 * `UntangleSync` logcat.
 */
internal enum class TodoErrorType(
    override val type: String,
    override val errorMsg: String,
    override val isHandledOnDomain: Boolean,
) : HttpErrorType {

    /** Placeholder key proving the seam end-to-end — no real server key exists yet. */
    UNKNOWN(
        type = "api.todo.unknown",
        errorMsg = "Unclassified todo server error (placeholder — real keys arrive with the backend)",
        isHandledOnDomain = true,
    ),
}
