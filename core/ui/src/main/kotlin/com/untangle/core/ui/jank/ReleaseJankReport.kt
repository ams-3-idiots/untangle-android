package com.untangle.core.ui.jank

import javax.inject.Inject

/**
 * Release-build [JankReport]: a deliberate **no-op seam**. Bound in the `release` build
 * type (see src/release JankReportModule); mirrors core:analytics' build-type split.
 *
 * TODO(jank-upload): batch-upload [JankSnapshot]s to the serverless backend once remote
 *  wiring is confirmed — transport goes through core:network's shared `Retrofit`
 *  elements (coordinate with network-engineer) and must be gated behind sampling so
 *  release traffic stays cheap. Until then release builds aggregate and drop.
 */
internal class ReleaseJankReport @Inject constructor() : JankReport {

    override fun report(snapshot: JankSnapshot) {
        // Intentionally empty — remote sink not wired yet (remote backend undecided).
    }
}
