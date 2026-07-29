package com.untangle.core.analytics.tti

/**
 * A milestone inside a TTI trace. Consumers mark the points that split a wait into parts
 * they can act on; the set grows as flows are instrumented.
 */
enum class TtiStage {
    SESSION_READY,
    RESPONSE,
    RETRY,
}
