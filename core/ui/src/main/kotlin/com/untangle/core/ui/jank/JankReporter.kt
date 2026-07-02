package com.untangle.core.ui.jank

import androidx.metrics.performance.FrameData
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Aggregating jank collector (AndroidArchi JankReporter pattern, TEA-251).
 *
 * Replaces the previous per-frame `Log.v` with **bucketed aggregation**: every frame
 * delivered by the app's `JankStats` instance is folded into a running bucket
 * (total/jank/frozen counts, max/sum durations, jank-state tags), and only *segment
 * summaries* ([JankSnapshot]) are handed to the [JankReport] sink.
 *
 * Reporting rules:
 * - **Frozen frame** (≥ 700ms, Android Vitals threshold): reported **immediately** as a
 *   single-frame snapshot, separately from the running bucket (which keeps going).
 * - **Threshold**: once the bucket holds ≥ [MIN_SAMPLE_FRAMES] frames **and** its jank
 *   ratio is ≥ [JANK_RATIO_THRESHOLD], it is reported ([JankSnapshot.Reason.THRESHOLD_EXCEEDED])
 *   and reset — keeps sustained jank visible without per-frame spam.
 * - **Flush points**: page enter/exit ([onPageEnter]/[onPageExit], wired through
 *   `TrackPageJank`), scroll boundaries ([onScrollStart]/[onScrollEnd], wired through
 *   `TrackScrollJank`), and app background ([onAppBackground], `MainActivity.onStop`)
 *   force-report the residual bucket so segments stay cleanly attributed.
 *
 * Page attribution uses a small **page stack** rather than a single field so the Chat
 * overlay (`ModalBottomSheet` over the Todo page) attributes correctly: entering
 * `ChatRoute` pushes it on top of `TodoRoute`, and dismissing it falls back to
 * `TodoRoute` without requiring the underlying page to "re-enter".
 *
 * Threading: `JankStats` delivers frames on its own handler thread (API 24+) while the
 * page/scroll hooks arrive on the main thread, so all mutation is `@Synchronized`.
 * [FrameData] is volatile (reused by JankStats) — it is read synchronously and never
 * retained.
 */
@Singleton
class JankReporter @Inject constructor(
    private val jankReport: JankReport,
) {

    private val pageStack = ArrayDeque<String>()

    // Running bucket. Durations are accumulated in nanos (exact) and converted to
    // milliseconds only when a snapshot is built.
    private var totalFrames = 0
    private var jankFrames = 0
    private var frozenFrames = 0
    private var maxFrameDurationNanos = 0L
    private var sumFrameDurationNanos = 0L
    private val jankStates = LinkedHashMap<String, Int>()

    private val currentPage: String
        get() = pageStack.lastOrNull() ?: UNKNOWN_PAGE

    /** Folds one frame into the bucket. Called from the app's `JankStats.OnFrameListener`. */
    @Synchronized
    fun onFrame(frameData: FrameData) {
        val durationNanos = frameData.frameDurationUiNanos
        totalFrames++
        sumFrameDurationNanos += durationNanos
        if (durationNanos > maxFrameDurationNanos) maxFrameDurationNanos = durationNanos

        if (frameData.isJank) {
            jankFrames++
            for (state in frameData.states) {
                val tag = "${state.key}=${state.value}"
                jankStates[tag] = (jankStates[tag] ?: 0) + 1
            }
        }

        if (durationNanos >= FROZEN_FRAME_THRESHOLD_NANOS) {
            frozenFrames++
            // Immediate single-frame report, separate from the running bucket.
            jankReport.report(
                JankSnapshot(
                    page = currentPage,
                    reason = JankSnapshot.Reason.FROZEN_FRAME,
                    totalFrames = 1,
                    jankFrames = 1,
                    frozenFrames = 1,
                    maxFrameDurationMs = durationNanos.nanosToMillis(),
                    sumFrameDurationMs = durationNanos.nanosToMillis(),
                    states = frameData.states.associate { "${it.key}=${it.value}" to 1 },
                ),
            )
        }

        if (totalFrames >= MIN_SAMPLE_FRAMES &&
            jankFrames.toDouble() / totalFrames >= JANK_RATIO_THRESHOLD
        ) {
            flush(JankSnapshot.Reason.THRESHOLD_EXCEEDED)
        }
    }

    /**
     * A page became current. Flushes the previous page's residual bucket (safety-net —
     * usually already flushed by its own [onPageExit]) and pushes [page] on the stack.
     */
    @Synchronized
    fun onPageEnter(page: String) {
        flush(JankSnapshot.Reason.PAGE_EXIT)
        pageStack.addLast(page)
    }

    /** A page left the screen. Flushes its bucket and pops it from the page stack. */
    @Synchronized
    fun onPageExit(page: String) {
        flush(JankSnapshot.Reason.PAGE_EXIT)
        val index = pageStack.lastIndexOf(page)
        if (index >= 0) pageStack.removeAt(index)
    }

    /**
     * A scroll gesture started. Cuts the current *idle* segment (reported as
     * [JankSnapshot.Reason.PAGE_EXIT] with no scrolling state tags) so the scroll
     * segment is measured in isolation.
     */
    @Synchronized
    fun onScrollStart() {
        flush(JankSnapshot.Reason.PAGE_EXIT)
    }

    /** A scroll gesture ended. Reports the scroll segment. */
    @Synchronized
    fun onScrollEnd() {
        flush(JankSnapshot.Reason.SCROLL_END)
    }

    /** The app went to the background (`MainActivity.onStop`). Force-flushes the residue. */
    @Synchronized
    fun onAppBackground() {
        flush(JankSnapshot.Reason.BACKGROUND)
    }

    /** Reports the bucket (if non-empty) with [reason] and resets it. */
    private fun flush(reason: JankSnapshot.Reason) {
        if (totalFrames == 0) return
        jankReport.report(
            JankSnapshot(
                page = currentPage,
                reason = reason,
                totalFrames = totalFrames,
                jankFrames = jankFrames,
                frozenFrames = frozenFrames,
                maxFrameDurationMs = maxFrameDurationNanos.nanosToMillis(),
                sumFrameDurationMs = sumFrameDurationNanos.nanosToMillis(),
                states = jankStates.toMap(),
            ),
        )
        totalFrames = 0
        jankFrames = 0
        frozenFrames = 0
        maxFrameDurationNanos = 0L
        sumFrameDurationNanos = 0L
        jankStates.clear()
    }

    private companion object {
        const val UNKNOWN_PAGE = "unknown"

        /** Android Vitals frozen-frame threshold: 700ms. */
        const val FROZEN_FRAME_THRESHOLD_NANOS = 700_000_000L

        /** Minimum bucket size before a threshold report may fire (~2s at 60fps). */
        const val MIN_SAMPLE_FRAMES = 120

        /** Jank ratio at/above which a sufficiently large bucket is reported. */
        const val JANK_RATIO_THRESHOLD = 0.05
    }
}

private fun Long.nanosToMillis(): Double = this / 1_000_000.0
