package com.untangle.app

import android.net.Uri
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.EntryLinkHandler
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
// Robolectric 4.14.1 은 SDK 35 까지만 지원해서 compileSdk 를 기본값으로 띄우면 시작에 실패한다.
@Config(sdk = [34], application = HiltTestApplication::class)
class EntryLinkHandlersTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var handlers: Set<@JvmSuppressWildcards EntryLinkHandler>

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun `Hilt 집합의 핸들러끼리 패턴의 scheme 과 host 가 겹치지 않는다`() {
        assertThat(handlers).isNotEmpty()

        assertThat(overlappingOrigins(handlers)).isEmpty()
    }

    @Test
    fun `다른 핸들러와 scheme 과 host 가 같은 패턴이 있으면 겹침으로 잡는다`() {
        val first = FakeHandler("untangle-widget://home")
        val second = FakeHandler("UNTANGLE-WIDGET://Home/{id}")
        val third = FakeHandler("untangle-widget://add")

        val overlaps = overlappingOrigins(setOf(first, second, third))

        assertThat(overlaps.keys).containsExactly("untangle-widget" to "home")
    }

    @Test
    fun `한 핸들러가 같은 scheme 과 host 의 패턴을 여럿 가져도 겹침이 아니다`() {
        val handler = FakeHandler("untangle-widget://task/{taskId}", "untangle-widget://task/sample")

        assertThat(overlappingOrigins(setOf(handler))).isEmpty()
    }

    private fun overlappingOrigins(handlers: Set<EntryLinkHandler>): Map<Pair<String, String>, List<EntryLinkHandler>> =
        handlers
            .flatMap { handler -> handler.patterns.map { pattern -> origin(pattern) to handler } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, owners) -> owners.distinct() }
            .filterValues { it.size > 1 }

    private fun origin(pattern: String): Pair<String, String> {
        val uri = Uri.parse(pattern)
        return uri.scheme.orEmpty().lowercase() to uri.host.orEmpty().lowercase()
    }

    private class FakeHandler(vararg patterns: String) : EntryLinkHandler {
        override val patterns: List<String> = patterns.toList()

        override fun match(uri: Uri): NavKey? = null
    }
}
