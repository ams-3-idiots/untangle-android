package com.untangle.core.network.di

import javax.inject.Qualifier

/**
 * Qualifier for the build-type-provided mock interceptor set
 * (`@MockTransport Set<Interceptor>`) installed on the shared OkHttp stack.
 *
 * The set defaults to **empty** via `@Multibinds` (see [MockSeamModule]);
 * only the **debug source set** contributes to it (`MockTransportModule` →
 * `MockInterceptor`, TEA-256). Release builds contain neither the contribution
 * nor the mock classes, so `NetworkModule` (main) stays free of any
 * `BuildConfig` branching or mock references.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class MockTransport
