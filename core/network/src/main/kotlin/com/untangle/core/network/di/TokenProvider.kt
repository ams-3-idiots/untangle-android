package com.untangle.core.network.di

/**
 * Auth seam. `null` = 요청을 미인증으로 내보낸다. **non-suspend** — 동기 OkHttp `Interceptor`가
 * `runBlocking` 없이 읽어야 한다.
 */
fun interface TokenProvider {
    fun token(): String?
}
