package com.untangle.core.network

import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import retrofit2.Response

/**
 * Unwraps a Retrofit [Response] — the transport-level error contract of `:core:network`
 * (pinned by ResponseUnwrapperTest):
 *
 *  - HTTP 2xx with body → returns the body (`T`)
 *  - HTTP 2xx with null body → throws [IllegalStateException]
 *  - non-2xx → throws [HttpResponseException] (raw error body carried as `cause?.message`)
 *
 * **Offline/transport failures are NOT mapped here** — with no CallAdapter in the stack, an
 * [java.io.IOException] propagates as-is from the suspend call itself; the feature Repository's
 * `runCatching` is the single place distinguishing the three failure families (HTTP/offline/other).
 */
fun <T> checkResponse(response: Response<T>): T {
    if (response.isSuccessful) {
        return response.body()
            ?: throw IllegalStateException(
                "Successful response with null body: ${response.raw().request.url}",
            )
    }
    val errorBody = response.errorBody()?.string()
    throw HttpResponseException(
        status = HttpResponseStatus.create(response.code()),
        rawCode = response.code(),
        errorRequestUrl = response.raw().request.url.toString(),
        msg = "Http Request Failed (${response.code()}) ${response.message()}, $errorBody",
        cause = errorBody?.let(::Throwable),
    )
}

/**
 * [checkResponse] + transform in one call: unwraps the body then maps it.
 * Failure behavior is identical to the plain overload.
 */
inline fun <T, R> checkResponse(response: Response<T>, transform: (T) -> R): R =
    transform(checkResponse(response))

/**
 * [checkResponse] for **body-less** success (e.g. HTTP 204 No Content): 2xx → [Unit], non-2xx →
 * throws [HttpResponseException] identically to the generic overload. Exists because the generic
 * overload treats a 2xx null body as an error — which would misfire on a legitimate 204; a
 * `Response<Unit>` argument resolves to this non-generic overload, so the call site is 204-safe.
 */
fun checkResponse(response: Response<Unit>) {
    if (response.isSuccessful) return
    val errorBody = response.errorBody()?.string()
    throw HttpResponseException(
        status = HttpResponseStatus.create(response.code()),
        rawCode = response.code(),
        errorRequestUrl = response.raw().request.url.toString(),
        msg = "Http Request Failed (${response.code()}) ${response.message()}, $errorBody",
        cause = errorBody?.let(::Throwable),
    )
}
