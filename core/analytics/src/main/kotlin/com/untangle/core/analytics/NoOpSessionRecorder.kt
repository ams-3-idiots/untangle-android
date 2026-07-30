package com.untangle.core.analytics

/**
 * 아무것도 기록하지 않는다. Hilt 바인딩이 아니라 core:ui `LocalSessionRecorder`의 기본값이라
 * 프리뷰·테스트가 백엔드 없이 컴포즈된다.
 *
 * 그 생성이 다른 모듈에서 일어나므로 public([NoOpAnalyticsHelper]와 같은 이유).
 */
class NoOpSessionRecorder : SessionRecorder {
    override fun start() = Unit

    override fun enterScreen(name: String) = Unit

    override fun exitScreen(name: String) = Unit

    override fun setUserId(id: String?) = Unit
}
