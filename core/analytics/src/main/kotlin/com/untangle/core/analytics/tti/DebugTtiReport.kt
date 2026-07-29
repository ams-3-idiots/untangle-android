package com.untangle.core.analytics.tti

import android.util.Log
import java.util.Locale
import javax.inject.Inject

/**
 * Debug-build [TtiReport]. Echoes each finished trace as a **single** logcat line
 * (tag `UntangleTTI`). Bound in the `debug` build type (src/debug TtiReportModule).
 */
internal class DebugTtiReport @Inject constructor() : TtiReport {

    override fun report(snapshot: TtiSnapshot) {
        val stagesPart =
            if (snapshot.stages.isEmpty()) {
                ""
            } else {
                snapshot.stages.joinToString(prefix = " | ", separator = " ") { it.format() }
            }
        Log.d(
            TAG,
            "trace=${snapshot.trace} outcome=${snapshot.outcome} " +
                "total=${snapshot.totalMs}ms" + stagesPart,
        )
    }

    private fun TtiSnapshot.Stage.format(): String {
        val name = stage.name.lowercase(Locale.US)
        val metadataPart = if (metadata.isEmpty()) "" else metadata.toString()
        return "$name=${atMs}ms(+$deltaMs)$metadataPart"
    }

    private companion object {
        const val TAG = "UntangleTTI"
    }
}
