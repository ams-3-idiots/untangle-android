package com.untangle.core.network.error

/**
 * Thrown by [com.untangle.core.network.checkResponse] for any non-2xx HTTP response — the
 * **single HTTP failure type** of `:core:network`. Translating it into domain errors is the
 * feature Repository's job; this type only carries the transport facts: [status] (coarse enum),
 * [rawCode] (exact numeric code), [errorRequestUrl] (log/debug aid) and `cause?.message`
 * (raw error body — what [matchErrorTypeOrNull] matches a feature's [HttpErrorType] against).
 *
 * Transport failures (no connectivity / socket / timeout) are **not** this type — they
 * surface as plain [java.io.IOException] from the call itself.
 */
class HttpResponseException(
    val status: HttpResponseStatus,
    val rawCode: Int,
    val errorRequestUrl: String,
    msg: String? = null,
    cause: Throwable? = null,
) : Exception(msg, cause)
