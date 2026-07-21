package com.untangle.core.network

import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import retrofit2.Response

/**
 * Unwraps a Retrofit [Response], returning the decoded body on success and
 * **throwing** on failure — the transport-level error contract of `:core:network`
 * (TEA-250, replacing the former CallAdapter-based result-wrapper design).
 *
 * Feature services declare `suspend fun getX(): Response<XDto>` and the feature's
 * `data/` layer unwraps every call through this helper:
 *
 *  - HTTP 2xx with body → returns the body (`T`)
 *  - HTTP 2xx with null body → throws [IllegalStateException]
 *  - non-2xx → throws [HttpResponseException] (status + rawCode + request URL;
 *    raw error body carried as `cause?.message`)
 *
 * **Offline/transport failures are NOT mapped here.** With no CallAdapter in the
 * stack, an [java.io.IOException] (no connectivity, socket reset, timeout) propagates
 * as-is from the suspend call itself before this helper ever runs. The feature
 * Repository is the single place that distinguishes the three failure families —
 * typically:
 *
 * ```kotlin
 * runCatching { checkResponse(service.getTodos()) }
 *     .fold(
 *         onSuccess = { ... },
 *         onFailure = { e ->
 *             when (e) {
 *                 is HttpResponseException -> ... // server said no (rawCode/status)
 *                 is IOException -> ...           // offline / transport
 *                 else -> ...                     // deserialization bug, etc.
 *             }
 *         },
 *     )
 * ```
 *
 * Adapted from the AndroidArchi reference (`BaseRemoteDataSource.checkResponse`) as a
 * **top-level function** — Untangle features do not inherit a base datasource class.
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
 * [checkResponse] + transform in one call: unwraps the body then maps it, e.g.
 * `checkResponse(service.getTodos()) { dtos -> dtos.mapNotNull { it.toEntity() } }`.
 * Failure behavior is identical to the plain overload.
 */
inline fun <T, R> checkResponse(response: Response<T>, transform: (T) -> R): R =
    transform(checkResponse(response))

/**
 * [checkResponse] for **body-less** success responses — e.g. HTTP 204 No Content, as
 * returned by report submission (`POST reports` → `Response<Unit>`).
 *
 *  - HTTP 2xx (body present or not) → returns [Unit]
 *  - non-2xx → throws [HttpResponseException] (status + rawCode + request URL; raw error
 *    body carried as `cause?.message`), identical to the generic overload
 *
 * This exists because the generic `checkResponse<T>` treats a 2xx response with a null
 * body as an [IllegalStateException] — which would misfire on a legitimate 204. A
 * `Response<Unit>` argument resolves to this more-specific non-generic overload rather
 * than the generic `Response<T>`, so `checkResponse(service.submitReport(...))` is
 * unambiguous and 204-safe.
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
