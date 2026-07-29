package com.untangle.core.analytics.tti

import javax.inject.Inject

/**
 * Release-build [TtiReport]: a deliberate **no-op seam**. Bound in the `release` build
 * type (src/release TtiReportModule).
 *
 * TODO(tti-upload): forward [TtiSnapshot]s to the serverless backend once remote wiring is
 *  confirmed — transport goes through core:network's shared `Retrofit` elements
 *  (coordinate with network-engineer) and must be sampled so release traffic stays cheap.
 *  Until then release builds measure and drop.
 */
internal class ReleaseTtiReport @Inject constructor() : TtiReport {

    override fun report(snapshot: TtiSnapshot) {
        // Intentionally empty — remote sink not wired yet (remote backend undecided).
    }
}
