package com.untangle.core.network

/**
 * Transport-level outcome of a single HTTP call.
 *
 * This is a **public** element of `:core:network`: features reference it directly
 * in their own Retrofit service signatures, e.g.
 * `@GET("todos") suspend fun getTodos(): ApiResult<List<TodoDto>>`.
 *
 * [Success] holds the feature's own DTO directly — there is **no common success
 * envelope** in this module (no shared `data` wrapper to unwrap). If a backend
 * wraps payloads under `data`, the owning feature models that in its own DTO.
 */
sealed interface ApiResult<out T> {

    /** HTTP 2xx with a decoded body of the feature's DTO type [T]. */
    data class Success<T>(val data: T) : ApiResult<T>

    /** Any non-successful outcome. Never throws to the caller. */
    sealed interface Error : ApiResult<Nothing> {

        /** Non-2xx HTTP response. [body] is the raw error body, if any. */
        data class Http(val code: Int, val body: String?) : Error

        /** Transport failure (no connectivity / socket / timeout — an [java.io.IOException]). */
        data object Offline : Error

        /** Anything else (e.g. body deserialization failure). */
        data class Unknown(val throwable: Throwable) : Error
    }
}
