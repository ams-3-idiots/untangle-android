package com.untangle.feature.chat.domain.model

/**
 * The chat slice's domain-level classification of an AI call failure [#120] — the presentation-facing
 * error (like feature:todo's old `SyncError`). `data/repository/`'s single `runCatching` translation
 * point maps the transport exceptions (`HttpResponseException` / `IOException` / other) into one of
 * these, so no transport type leaks past `data/`; the ViewModel turns it into a one-shot snackbar
 * message. Feature-local, `internal`.
 *
 * - [QUOTA]           429 — the user's AI quota for the window is exhausted.
 * - [UPSTREAM]        503 — the LLM upstream is temporarily unavailable (already retried with the same
 *                     Idempotency-Key before surfacing).
 * - [VALIDATION]      422 — the request failed server validation.
 * - [SESSION_EXPIRED] 404 — the referenced AI session no longer exists.
 * - [OFFLINE]         no connectivity / transport failure (`IOException`).
 * - [UNKNOWN]         any other HTTP code, a null body, or a deserialization failure.
 */
internal enum class ChatError {
    QUOTA,
    UPSTREAM,
    VALIDATION,
    SESSION_EXPIRED,
    OFFLINE,
    UNKNOWN,
}
