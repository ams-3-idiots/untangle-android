package com.untangle.core.ui.jank

import javax.inject.Inject

/**
 * TODO(jank-upload): batch-upload [JankSnapshot]s to the serverless backend once remote
 *  wiring is confirmed — transport goes through core:network's shared `Retrofit`
 *  elements (coordinate with network-engineer) and must be gated behind sampling so
 *  release traffic stays cheap. Until then release builds aggregate and drop.
 */
internal class ReleaseJankReport @Inject constructor() : JankReport {

    override fun report(snapshot: JankSnapshot) {
        // 원격 sink 미배선(위 TODO).
    }
}
