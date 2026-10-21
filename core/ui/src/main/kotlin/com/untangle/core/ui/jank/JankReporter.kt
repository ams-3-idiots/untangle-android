package com.untangle.core.ui.jank

import androidx.metrics.performance.FrameData
import javax.inject.Inject
import javax.inject.Singleton

/**
 * `JankStats`는 자기 핸들러 스레드로 프레임을 주고 page/scroll 훅은 메인 스레드로 오므로 모든
 * 변이가 `@Synchronized`다. [FrameData]는 JankStats가 재사용하는 가변 객체라 붙잡아 두면 안 된다.
 */
@Singleton
class JankReporter @Inject constructor(
    private val jankReport: JankReport,
) {

    private val pageStack = ArrayDeque<String>()

    private var totalFrames = 0
    private var jankFrames = 0
    private var frozenFrames = 0
    private var maxFrameDurationNanos = 0L
    private var sumFrameDurationNanos = 0L
    private val jankStates = LinkedHashMap<String, Int>()

    private val currentPage: String
        get() = pageStack.lastOrNull() ?: UNKNOWN_PAGE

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
            // 즉시 단건 보고 — 진행 중인 버킷과 별개다(버킷은 계속 누적).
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

    @Synchronized
    fun onPageEnter(page: String) {
        flush(JankSnapshot.Reason.PAGE_EXIT)
        pageStack.addLast(page)
    }

    @Synchronized
    fun onPageExit(page: String): String? {
        flush(JankSnapshot.Reason.PAGE_EXIT)
        val index = pageStack.lastIndexOf(page)
        if (index >= 0) pageStack.removeAt(index)
        return pageStack.lastOrNull()
    }

    /** 진행 중인 *idle* 세그먼트를 끊어 스크롤 구간이 따로 측정되게 한다. */
    @Synchronized
    fun onScrollStart() {
        flush(JankSnapshot.Reason.PAGE_EXIT)
    }

    @Synchronized
    fun onScrollEnd() {
        flush(JankSnapshot.Reason.SCROLL_END)
    }

    @Synchronized
    fun onAppBackground() {
        flush(JankSnapshot.Reason.BACKGROUND)
    }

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

        /** Android Vitals frozen-frame 기준. */
        const val FROZEN_FRAME_THRESHOLD_NANOS = 700_000_000L

        const val MIN_SAMPLE_FRAMES = 120

        const val JANK_RATIO_THRESHOLD = 0.05
    }
}

private fun Long.nanosToMillis(): Double = this / 1_000_000.0
