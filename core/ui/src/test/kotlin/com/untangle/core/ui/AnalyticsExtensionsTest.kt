package com.untangle.core.ui

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import org.junit.Test

/**
 * GA4의 Pages-and-screens 리포트는 screen class를 키로 잡는다 — `screen_class`가 빠지면 행이
 * 얇아지는 게 아니라 모든 화면이 하나로 합쳐진다.
 */
class AnalyticsExtensionsTest {

    @Test
    fun `screen_class는 넘기지 않으면 screen_name과 같은 값으로 나간다`() {
        val helper = RecordingAnalyticsHelper()

        helper.logScreenView("home")

        assertThat(helper.single("screen_view")).containsExactly(
            "screen_name", "home",
            "screen_class", "home",
        )
    }

    @Test
    fun `screen_class를 명시하면 기본값을 대체한다`() {
        val helper = RecordingAnalyticsHelper()

        helper.logScreenView("chat", "chat_onboarding")

        assertThat(helper.single("screen_view")).containsExactly(
            "screen_name", "chat",
            "screen_class", "chat_onboarding",
        )
    }

    @Test
    fun `이벤트 이름은 GA4 표준 screen_view다`() {
        val helper = RecordingAnalyticsHelper()

        helper.logScreenView("settings")

        assertThat(helper.events.map { it.first }).containsExactly("screen_view")
    }
}

/**
 * 로컬 사본 — feature:todo의 같은 페이크는 그 모듈 test 소스셋에 `internal`이고 저장소에
 * java-test-fixtures 모듈이 없어 공유되지 않는다.
 */
private class RecordingAnalyticsHelper : AnalyticsHelper {

    val events = mutableListOf<Pair<String, Map<String, Any?>>>()

    override fun logEvent(type: String, params: Map<String, Any?>) {
        events += type to params
    }

    override fun setUserId(id: String?) = Unit

    override fun setUserProperty(name: String, value: String?) = Unit

    fun single(type: String): Map<String, Any?> =
        events.filter { it.first == type }.map { it.second }.single()
}
