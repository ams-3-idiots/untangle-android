package com.untangle.core.ui.jank

/**
 * An aggregated, page-attributed summary of one *segment* of frames, produced by
 * [JankReporter] when a bucket is flushed (page/scroll boundary, app background,
 * jank threshold) or when a single frozen frame is reported immediately. The payload
 * handed to the [JankReport] sink — one snapshot per segment.
 *
 * @property page the page the frames are attributed to — a `core:navigation` NavKey
 *   simple name, maintained by [JankReporter]'s page stack.
 * @property totalFrames frames accumulated in the segment (`1` for
 *   [Reason.FROZEN_FRAME] snapshots, which describe a single frame).
 * @property jankFrames frames JankStats flagged as janky (`isJank`).
 * @property frozenFrames frames ≥ 700ms (Android Vitals frozen-frame threshold).
 * @property states JankStats state tags observed on *janky* frames, aggregated as
 *   `"key=value"` → count (e.g. `"todo:list=Scrolling=true" → 12`) — lets a sink
 *   attribute jank to a named UI state such as a scrolling list.
 */
data class JankSnapshot(
    val page: String,
    val reason: Reason,
    val totalFrames: Int,
    val jankFrames: Int,
    val frozenFrames: Int,
    val maxFrameDurationMs: Double,
    val sumFrameDurationMs: Double,
    val states: Map<String, Int>,
) {

    /** Fraction of frames in the segment that were janky, in `0.0..1.0`. */
    val jankRatio: Double
        get() = if (totalFrames == 0) 0.0 else jankFrames.toDouble() / totalFrames

    /** Mean frame duration of the segment, in milliseconds. */
    val avgFrameDurationMs: Double
        get() = if (totalFrames == 0) 0.0 else sumFrameDurationMs / totalFrames

    /**
     * Why the segment was closed and reported.
     *
     * - [PAGE_EXIT] — an **idle (non-scroll) segment** was closed: page exit, a new
     *   page entering (safety-net flush), or a scroll *starting* (idle residue cut so
     *   the scroll segment is measured in isolation). It does not always mean the user
     *   left the page — idle segments carry no `Scrolling=true` tag in [states].
     * - [BACKGROUND] — the app went to the background; residual bucket force-flushed.
     * - [SCROLL_END] — a scroll segment ended.
     * - [THRESHOLD_EXCEEDED] — the bucket hit the reporting threshold (≥ 120 frames
     *   **and** jank ratio ≥ 5%) and was reported + reset mid-segment.
     * - [FROZEN_FRAME] — a single frame ≥ 700ms, reported immediately and *separately*
     *   from the running bucket (which keeps accumulating).
     */
    enum class Reason {
        PAGE_EXIT,
        BACKGROUND,
        SCROLL_END,
        THRESHOLD_EXCEEDED,
        FROZEN_FRAME,
    }
}
