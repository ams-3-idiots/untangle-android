package com.untangle.feature.chat.data.di

import com.untangle.core.network.mock.MockFixture
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/**
 * Debug-only mock transport fixture [#91] (TEA-256 seam): serves a canned 2xx ack for
 * `POST /reports` so the report pipeline (`ReportService` → `checkResponse` → `runCatching`) runs
 * end-to-end on the emulator without the real AI-proxy backend. Lives in `src/debug` so **release
 * builds carry no fixture data and mock never touches production transport** (the `MockInterceptor`
 * that reads these fixtures exists only in the debug source set of core:network).
 *
 * Matching: `MockInterceptor` compares (method, encoded path) — `@POST("reports")` under the shared
 * placeholder baseUrl yields `"/reports"`. The body is `"{}"` so the kotlinx converter can decode the
 * `Response<Unit>` (an empty body would read back as a null body and trip `checkResponse`); the 200
 * status drives the success snackbar. Flip `statusCode` to 4xx/5xx here to rehearse the failure path.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object ChatMockFixtureModule {

    @Provides
    @IntoSet
    fun providesReportFixture(): MockFixture = MockFixture(
        method = "POST",
        path = "/reports",
        statusCode = 200,
        bodyJson = "{}",
        delayMillis = 400,
    )
}
