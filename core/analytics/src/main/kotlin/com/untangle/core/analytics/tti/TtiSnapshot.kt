package com.untangle.core.analytics.tti

/**
 * A finished TTI trace — the payload handed to the [TtiReport] sink, one per trace.
 *
 * @property trace stable identifier chosen by the consumer (e.g. `chat:brain_dump`).
 * @property totalMs elapsed from `start` to the close. For [TtiOutcome.TIMEOUT] this can
 *   exceed the tracker's timeout: traces are reclaimed at the next interaction, not by a
 *   timer, and the real elapsed time is reported rather than the threshold.
 * @property stages milestones in the order they were marked.
 */
data class TtiSnapshot(
    val trace: String,
    val outcome: TtiOutcome,
    val totalMs: Long,
    val stages: List<Stage>,
) {

    /**
     * @property atMs elapsed since the trace started.
     * @property deltaMs elapsed since the previous stage, or since the start when first.
     * @property metadata consumer-supplied tags for this milestone (e.g. `retry` → `1`).
     */
    data class Stage(
        val stage: TtiStage,
        val atMs: Long,
        val deltaMs: Long,
        val metadata: Map<String, String>,
    )
}
