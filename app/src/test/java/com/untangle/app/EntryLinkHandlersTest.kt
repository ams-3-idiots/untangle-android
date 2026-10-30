package com.untangle.app

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.core.deeplink.NoticeLinks
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.deeplink.Source
import com.untangle.feature.notice.api.NoticeNavKey
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.plan.api.PlanRequest
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import io.mockk.every
import io.mockk.mockk
import javax.inject.Inject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HiltTestApplication::class)
class EntryLinkHandlersTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var handlers: Set<@JvmSuppressWildcards EntryLinkHandler>

    @Inject
    lateinit var planLinks: PlanLinks

    @Inject
    lateinit var noticeLinks: NoticeLinks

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
    fun `푸시 출처로 만든 오늘 링크와 오늘 할 일 추가 링크는 핸들러 집합에서 하나만 맞고 같은 campaign_type 과 notification_id 의 푸시 출처로 돌아온다`() {
        val source = Source.Push("daily_return", "n1")

        val today = handlers.mapNotNull { it.match(planLinks.today(source)) }
        val add = handlers.mapNotNull { it.match(planLinks.add(source)) }

        val todayRequest = (today.single() as PlanNavKey).request as PlanRequest.ShowToday
        val addRequest = (add.single() as PlanNavKey).request as PlanRequest.AddToday
        assertThat(todayRequest.source).isEqualTo(source)
        assertThat(addRequest.source).isEqualTo(source)
    }

    @Test
    fun `푸시 출처로 만든 소식 링크는 핸들러 집합에서 하나만 맞고 같은 푸시 출처를 실은 소식 키로 돌아온다`() {
        val source = Source.Push("personal_notice", "n1")
        val link = noticeLinks.list(source)

        val matched = handlers.mapNotNull { it.match(link) }

        assertThat((matched.single() as NoticeNavKey).request?.source).isEqualTo(source)
    }

    @Test
    fun `다른 핸들러와 scheme 과 host 가 같은 패턴이 있으면 겹침으로 잡는다`() {
        val first = handlerOf("untangle-widget://home")
        val second = handlerOf("UNTANGLE-WIDGET://Home/{id}")
        val third = handlerOf("untangle-widget://add")

        val overlaps = overlappingOrigins(setOf(first, second, third))

        assertThat(overlaps.keys).containsExactly("untangle-widget" to "home")
    }

    @Test
    fun `한 핸들러가 같은 scheme 과 host 의 패턴을 여럿 가져도 겹침이 아니다`() {
        val handler = handlerOf("untangle-widget://task/{taskId}", "untangle-widget://task/sample")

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

    private fun handlerOf(vararg values: String): EntryLinkHandler =
        mockk { every { patterns } returns values.toList() }
}
