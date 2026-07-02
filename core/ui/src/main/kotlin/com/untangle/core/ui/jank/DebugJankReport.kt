package com.untangle.core.ui.jank

import android.util.Log
import java.util.Locale
import javax.inject.Inject

/**
 * Debug-build [JankReport]. Echoes each aggregated segment as a **single** logcat line
 * (tag `UntangleJank`) — replaces the old per-janky-frame `Log.v` spam. Bound in the
 * `debug` build type (see src/debug JankReportModule); mirrors core:analytics'
 * StubAnalyticsHelper role.
 */
internal class DebugJankReport @Inject constructor() : JankReport {

    override fun report(snapshot: JankSnapshot) {
        val statesPart =
            if (snapshot.states.isEmpty()) "" else " states=${snapshot.states}"
        Log.d(
            TAG,
            "page=${snapshot.page} reason=${snapshot.reason} " +
                "frames=${snapshot.totalFrames} " +
                "jank=${snapshot.jankFrames}(${PERCENT.format(Locale.US, snapshot.jankRatio * 100)}%) " +
                "frozen=${snapshot.frozenFrames} " +
                "max=${MILLIS.format(Locale.US, snapshot.maxFrameDurationMs)}ms " +
                "avg=${MILLIS.format(Locale.US, snapshot.avgFrameDurationMs)}ms" +
                statesPart,
        )
    }

    private companion object {
        const val TAG = "UntangleJank"
        const val PERCENT = "%.1f"
        const val MILLIS = "%.1f"
    }
}
