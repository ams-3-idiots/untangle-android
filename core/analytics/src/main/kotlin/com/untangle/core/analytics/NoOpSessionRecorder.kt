package com.untangle.core.analytics

/** core:ui가 `LocalSessionRecorder`의 기본값으로 직접 생성하므로 public. */
class NoOpSessionRecorder : SessionRecorder {
    override fun start() = Unit

    override fun enterScreen(name: String) = Unit

    override fun exitScreen(name: String) = Unit

    override fun setUserId(id: String?) = Unit
}
