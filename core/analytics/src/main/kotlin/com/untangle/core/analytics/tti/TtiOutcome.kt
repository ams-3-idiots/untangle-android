package com.untangle.core.analytics.tti

/**
 * How a TTI trace ended.
 *
 * - [SUCCESS] — the flow reached the interactive state it was measuring.
 * - [FAILURE] — the flow ended in an error the user saw.
 * - [BOUNCE] — the user left (or restarted the same flow) before it finished.
 * - [TIMEOUT] — the trace stayed open past the tracker's timeout and was reclaimed.
 */
enum class TtiOutcome {
    SUCCESS,
    FAILURE,
    BOUNCE,
    TIMEOUT,
}
