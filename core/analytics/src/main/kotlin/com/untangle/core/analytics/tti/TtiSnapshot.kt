package com.untangle.core.analytics.tti

/**
 * For [TtiOutcome.TIMEOUT] [totalMs] can exceed the tracker's timeout: traces are reclaimed
 * at the next interaction, not by a timer, and the real elapsed time is reported rather than
 * the threshold.
 */
data class TtiSnapshot(
    val trace: String,
    val outcome: TtiOutcome,
    val totalMs: Long,
    val stages: List<Stage>,
) {

    data class Stage(
        val stage: TtiStage,
        val atMs: Long,
        val deltaMs: Long,
        val metadata: Map<String, String>,
    )
}
