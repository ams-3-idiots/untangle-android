package com.untangle.core.network.error

/**
 * Thrown by [com.untangle.core.network.checkResponse] for any non-2xx HTTP response.
 *
 * This is the **single HTTP failure type** of `:core:network` (TEA-250, replacing the
 * former CallAdapter-based result-wrapper design). Feature `data/` layers catch it (e.g. via
 * `runCatching`) and translate it into their own domain errors — that translation is
 * the feature's job, this module only carries the transport facts:
 *
 *  - [status]  — coarse, type-safe classification ([HttpResponseStatus])
 *  - [rawCode] — the exact numeric HTTP code
 *  - [errorRequestUrl] — the URL of the failed request (log/debug aid)
 *  - `cause?.message` — the raw error body, when the server sent one; this is what
 *    [matchErrorTypeOrNull] matches a feature's [HttpErrorType] enum against
 *
 * Note: transport failures (no connectivity / socket / timeout) are **not** this type —
 * they surface as plain [java.io.IOException] from the call itself (see
 * [com.untangle.core.network.checkResponse]).
 *
 * Adapted from the AndroidArchi reference (`HttpResponseException`).
 */
class HttpResponseException(
    val status: HttpResponseStatus,
    val rawCode: Int,
    val errorRequestUrl: String,
    msg: String? = null,
    cause: Throwable? = null,
) : Exception(msg, cause)
