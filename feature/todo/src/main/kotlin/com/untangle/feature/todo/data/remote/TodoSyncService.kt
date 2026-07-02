package com.untangle.feature.todo.data.remote

import retrofit2.Response
import retrofit2.http.GET

/**
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정.
 *
 * This feature's **own** remote datasource, created from the configured shared [retrofit2.Retrofit]
 * that core:network provides (`TodoNetworkModule` in `di/`). Declaration only — no unwrapping,
 * no branching, no try/catch here (api-dto-code-gen §4/§7): every call returns Retrofit's
 * standard [Response] (there is no CallAdapter, TEA-250) and the data layer unwraps it through
 * `checkResponse(...)`, the single point that throws `HttpResponseException` on non-2xx.
 *
 * No `@Headers` either: `Accept` comes from the shared HeaderInterceptor and `Authorization`
 * from AuthInterceptor + TokenProvider (both core:network-owned).
 *
 * In debug builds `GET /todos` is served by the registered `MockFixture`
 * (`TodoMockFixtureModule`, `src/debug`) — the real baseUrl is still a placeholder.
 */
internal interface TodoSyncService {

    @GET("todos")
    suspend fun getTodos(): Response<TodoListDto>
}
