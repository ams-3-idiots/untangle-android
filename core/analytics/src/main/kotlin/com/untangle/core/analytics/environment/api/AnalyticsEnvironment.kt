package com.untangle.core.analytics.environment.api

interface AnalyticsEnvironment {
    /**
     * [buildType]은 `debug` | `release` | `benchmark` — 이 모듈의 `BuildConfig.BUILD_TYPE`은
     * benchmark 앱 빌드에서도 `release`라 답하므로 값은 `:app`만 정확히 안다. 프로세스당 한 번,
     * 첫 이벤트보다 먼저 부르며 두 번째 호출부터는 무시된다.
     */
    fun start(buildType: String)
}
