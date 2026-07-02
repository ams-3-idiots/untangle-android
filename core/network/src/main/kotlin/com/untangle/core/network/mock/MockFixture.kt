package com.untangle.core.network.mock

/**
 * A canned HTTP response a feature registers so its TEA-250 pipeline
 * (`service returning Response<Dto>` → `checkResponse` → `runCatching` translation)
 * can be exercised **without a real server** (TEA-256).
 *
 * ### How it is consumed
 * Fixtures are collected through a Hilt multibinding (`Set<MockFixture>`, default
 * empty — see `MockSeamModule`) and served by a **debug-source-set-only**
 * `MockInterceptor` on the shared OkHttp stack. In **release** builds that
 * interceptor does not exist, so registered fixtures are inert data and every
 * request goes to the real network — mock never touches production transport.
 *
 * ### How a feature registers one
 * Contribute from a feature `di/` module — preferably in the feature's own
 * `src/debug` source set so release builds carry no fixture data either
 * (keeping it in `src/main` is still *safe*, just dead weight):
 *
 * ```kotlin
 * @Module
 * @InstallIn(SingletonComponent::class)
 * internal object TodoMockFixtureModule {
 *     @Provides
 *     @IntoSet
 *     fun providesTodosFixture(): MockFixture = MockFixture(
 *         path = "/todos",
 *         bodyJson = """[{"id":1,"title":"mock"}]""",
 *         delayMillis = 400,
 *     )
 * }
 * ```
 *
 * ### Matching rules
 * - [method] is compared case-insensitively against the request method.
 * - [path] is compared against the request URL's **encoded path, query excluded**
 *   (a service `@GET("todos")` under the shared baseUrl yields `"/todos"` —
 *   always declare the fixture path with the leading `/`).
 * - Register at most one fixture per (method, path) pair — duplicates resolve
 *   in unspecified multibinding order.
 * - Unmatched requests proceed to the real network; with the placeholder
 *   baseUrl (`https://example.com/`) that call will fail, so every endpoint a
 *   demo exercises needs a fixture until the real backend lands.
 *
 * This seam is a **development aid, not a product contract**: it asserts nothing
 * about the future backend. When the real server arrives, fixtures are simply
 * deleted — feature service/DTO/Repository code stays untouched.
 */
data class MockFixture(
    /** HTTP method to match, case-insensitive. */
    val method: String = "GET",
    /** Encoded URL path to match, query excluded — e.g. `"/todos"`. */
    val path: String,
    /** HTTP status code of the fabricated response (drive error paths with 4xx/5xx). */
    val statusCode: Int = 200,
    /** Response body, served as `Content-Type: application/json`. */
    val bodyJson: String,
    /** Simulated network latency before the response is returned. */
    val delayMillis: Long = 0,
)
