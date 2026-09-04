package com.untangle.core.analytics.replay.impl

import com.untangle.core.analytics.replay.api.SessionRecorder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * dev flavor 에는 Clarity SDK 가 아예 없다(`prodImplementation`) — 세션 리플레이는 스토어 빌드만
 * 수집한다. 설정 화면의 "화면 이용 기록" 스위치는 여기서도 값을 저장하지만 끌 수집이 없고,
 * 수집 여부를 읽을 이유도 없어 `SessionRecordingPreference` 를 주입받지 않는다.
 */
@Singleton
internal class StubSessionRecorder @Inject constructor() : SessionRecorder {
    override fun start() = Unit

    override fun enterScreen(name: String) = Unit

    override fun exitScreen(name: String) = Unit

    override fun setUserId(id: String?) = Unit
}
