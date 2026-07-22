package com.untangle.feature.settings.data.remote.service

import retrofit2.Response
import retrofit2.http.DELETE

/**
 * This feature's own Retrofit service for the account resource, created from the shared
 * [retrofit2.Retrofit] that core:network configures (see
 * [com.untangle.feature.settings.data.di.AccountServiceModule]). Returns the raw [Response]
 * (no CallAdapter, TEA-250) — the RemoteDataSource unwraps it via `checkResponse`. No
 * `@Headers`: Accept / Authorization are core:network interceptor concerns (the account the
 * server deletes is the one the Authorization token identifies).
 */
internal interface AccountService {

    /**
     * Delete the signed-in account (#150). No path/query/body — the caller is identified by
     * the auth header. Success = 204 No Content (body is irrelevant → [Unit]).
     *
     * The path is relative with **no leading slash**: the shared Retrofit's baseUrl already
     * ends in `/api/v1/`, so a leading slash would resolve to `/me` and drop the version
     * prefix (the `api/v1/auth/login` duplication bug, #113).
     */
    @DELETE("me")
    suspend fun deleteAccount(): Response<Unit>
}
