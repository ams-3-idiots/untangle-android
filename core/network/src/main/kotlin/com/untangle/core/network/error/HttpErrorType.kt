package com.untangle.core.network.error

/**
 * Contract for a **feature-owned** error-type enum.
 *
 * Each feature that needs to react to specific server error keys declares its own
 * `enum class` (in its `data/` or `domain/`) implementing this interface, e.g.:
 *
 * ```kotlin
 * internal enum class TodoErrorType(
 *     override val type: String,
 *     override val errorMsg: String,
 *     override val isHandledOnDomain: Boolean,
 * ) : HttpErrorType {
 *     DUPLICATE("api.todo.duplicate", "Todo already exists", true),
 * }
 * ```
 *
 * [matchErrorTypeOrNull] then matches an [HttpResponseException]'s error body against
 * those entries. There is **no shared error enum** in `:core:network` — error semantics
 * are feature-owned, only this seam is shared.
 *
 * Adapted from the AndroidArchi reference (`HttpErrorType`).
 */
interface HttpErrorType {
    /** Server error key this entry matches. Convention: `api.<feature>.<reason>`. */
    val type: String

    /** Developer-facing description (log/debug aid — user copy is presentation's job). */
    val errorMsg: String

    /** Whether the feature handles this error explicitly in its domain/data layer. */
    val isHandledOnDomain: Boolean
}
