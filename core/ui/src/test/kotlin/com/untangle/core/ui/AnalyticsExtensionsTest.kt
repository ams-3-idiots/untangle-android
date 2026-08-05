package com.untangle.core.ui

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import org.junit.Test

/**
 * Pins the `screen_view` payload. GA4's Pages-and-screens report keys on screen class, so a missing
 * `screen_class` is not a thinner row — it merges every screen into one.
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

    /** [type] 이벤트가 정확히 1건일 때 그 파라미터 맵. */
    fun single(type: String): Map<String, Any?> =
        events.filter { it.first == type }.map { it.second }.single()
}
