package com.untangle.feature.chat.domain.model

import com.untangle.core.network.error.HttpResponseStatus

/**
 * The result of an AI co-planning call [#120] — [Success] with the domain value, or a [Failure]
 * classified only by HTTP status. Error handling is intentionally coarse: there is **no per-feature
 * error enum** — `data/repository/`'s single `runCatching` translation point maps a transport failure
 * to its [HttpResponseStatus] ([status]), or `null` when the request never reached the server
 * (offline / transport failure). The ViewModel turns that into a one-shot snackbar. So no transport
 * *exception* leaks past `data/` — only the coarse status enum crosses (core:network vocabulary,
 * mirroring AndroidArchi). Feature-local, `internal`.
 */
internal sealed interface ChatOutcome<out T> {

    /** The call succeeded — [value] is the domain result. */
    data class Success<T>(val value: T) : ChatOutcome<T>

    /**
     * The call failed. [status] = the server's HTTP status for a non-2xx response, or `null` for a
     * transport/offline failure (no HTTP response was received).
     */
    data class Failure(val status: HttpResponseStatus?) : ChatOutcome<Nothing>
}
