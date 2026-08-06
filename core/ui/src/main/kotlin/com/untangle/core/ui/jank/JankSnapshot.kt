package com.untangle.core.ui.jank

/**
 * @property page `core:navigation` NavKey 단순명 — [JankReporter]의 페이지 스택이 관리한다.
 * @property states *janky* 프레임의 상태 태그를 `"key=value"` → count 로 집계.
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

    val jankRatio: Double
        get() = if (totalFrames == 0) 0.0 else jankFrames.toDouble() / totalFrames

    val avgFrameDurationMs: Double
        get() = if (totalFrames == 0) 0.0 else sumFrameDurationMs / totalFrames

    /**
     * [PAGE_EXIT]는 이름과 달리 "사용자가 페이지를 떠났다"를 뜻하지 않는다 — idle(비스크롤)
     * 세그먼트가 닫힌 모든 경우(페이지 퇴장·새 페이지 진입 시 안전망 flush·스크롤 시작)다.
     */
    enum class Reason {
        PAGE_EXIT,
        BACKGROUND,
        SCROLL_END,
        THRESHOLD_EXCEEDED,
        FROZEN_FRAME,
    }
}
