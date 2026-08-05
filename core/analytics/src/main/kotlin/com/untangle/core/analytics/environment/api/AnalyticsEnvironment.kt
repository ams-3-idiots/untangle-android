package com.untangle.core.analytics.environment.api

/**
 * 이 프로세스가 어느 빌드에서 왔는지 계측 백엔드에 한 번 알리는 seam. debug·benchmark 이벤트가
 * 프로덕션과 **같은 GA4 속성**으로 들어오므로(그래야 배포 전에 DebugView로 택소노미를 검증할 수
 * 있다) 태그가 없으면 내부 트래픽을 걸러낼 방법이 없다.
 *
 * [SessionRecorder.start]와 같은 push 형상 — 컴포지션 루트가 밀어 넣는다.
 */
interface AnalyticsEnvironment {
    /**
     * [buildType]은 `debug` | `release` | `benchmark`.
     *
     * **값이 밖에서 오는 이유**: 라이브러리 모듈은 debug/release 두 variant만 빌드하고 app의
     * benchmark buildType은 `matchingFallbacks = ["release"]`로 참여하므로, 이 모듈의
     * `BuildConfig.BUILD_TYPE`은 benchmark 앱 빌드에서 `release`라고 답한다. 진짜 build type을
     * 아는 것은 `:app`뿐이다.
     *
     * 프로세스당 한 번, **첫 이벤트보다 먼저**. 두 번째 호출부터는 무시된다.
     */
    fun start(buildType: String)
}
