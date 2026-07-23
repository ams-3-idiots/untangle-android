package com.untangle.core.network.error

/**
 * Contract for a **feature-owned** error-type enum. Each feature that reacts to specific
 * server error keys declares its own `enum class` implementing this interface, and
 * [matchErrorTypeOrNull] matches an [HttpResponseException]'s error body against its entries.
 * There is **no shared error enum** in `:core:network` — error semantics are feature-owned,
 * only this seam is shared.
 */
interface HttpErrorType {
    /** Server error key this entry matches. Convention: `api.<feature>.<reason>`. */
    val type: String

    /** Developer-facing description (log/debug aid — user copy is presentation's job). */
    val errorMsg: String

    /** Whether the feature handles this error explicitly in its domain/data layer. */
    val isHandledOnDomain: Boolean
}
