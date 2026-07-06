package com.untangle.feature.todo.domain.model

/**
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정.
 *
 * Feature-owned domain classification of a remote sync failure. The `data/repository/`
 * implementation is the **single place** that translates transport exceptions
 * (`HttpResponseException` / `IOException` / anything else) into these values
 * (api-dto-code-gen §7) — nothing above `data/repository/` ever sees a transport exception.
 *
 * Offline-first: a sync failure is a *side note*, never a blank screen — Room (SSOT)
 * keeps feeding the observed Flow, and presentation surfaces the error as a one-shot
 * SideEffect (snackbar) at most.
 */
internal enum class SyncError {
    /** No connectivity / transport failure (`IOException`) — cached todos keep the screen alive. */
    OFFLINE,

    /** Server-side failure (HTTP 5xx) — worth retrying later. */
    SERVER,

    /** HTTP 401 — session/auth flow is undecided; demo only reports it. */
    UNAUTHORIZED,

    /** Everything else: unexpected 4xx, deserialization failure, null body, ... */
    UNKNOWN,
}
