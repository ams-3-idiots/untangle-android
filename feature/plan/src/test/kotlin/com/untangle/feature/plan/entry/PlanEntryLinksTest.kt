package com.untangle.feature.plan.entry

import android.net.Uri
import androidx.core.net.toUri
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.untangle.core.deeplink.EntrySource
import com.untangle.core.navigation.PlanRequest
import com.untangle.core.navigation.PlanRoute
import com.untangle.core.navigation.Source
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlanEntryLinksTest {

    private val links = PlanEntryLinks()

    private fun published(): List<Uri> = listOf(
        links.today(EntrySource.WIDGET, 3),
        links.add(EntrySource.WIDGET, 3),
        links.task("t1", EntrySource.WIDGET, isSample = true, remainingCount = 3),
        links.task("t1", EntrySource.NOTIFICATION, isSample = false, reservationId = "t1:1780000000000"),
    )

    private fun requestOf(uri: Uri): PlanRequest? {
        val request = (links.match(uri) as PlanRoute?)?.request ?: return null
        assertThat(request.id).isNotEmpty()
        return when (request) {
            is PlanRequest.ShowToday -> request.copy(id = "")
            is PlanRequest.AddToday -> request.copy(id = "")
            is PlanRequest.OpenTask -> request.copy(id = "")
        }
    }

    private fun requestOf(link: String): PlanRequest? = requestOf(link.toUri())

    @Test
    fun `위젯과 알림이 만드는 링크 넷은 지금 문자열과 같고 위젯 행에만 day 가 없다`() {
        assertThat(published().map { it.toString() }).containsExactly(
            "untangle-widget://home?remaining=3",
            "untangle-widget://add?remaining=3",
            "untangle-widget://task/t1?remaining=3&is_sample=true",
            "untangle-reminder://task/t1?reservation_id=t1%3A1780000000000&is_sample=false",
        ).inOrder()
    }

    @Test
    fun `만든 링크 넷을 핸들러에 넘기면 같은 요청과 진입 값이 나온다`() {
        assertThat(published().map(::requestOf)).containsExactly(
            PlanRequest.ShowToday(id = "", source = Source.Widget(3)),
            PlanRequest.AddToday(id = "", source = Source.Widget(3)),
            PlanRequest.OpenTask(taskId = "t1", id = "", isSample = true, source = Source.Widget(3)),
            PlanRequest.OpenTask(
                taskId = "t1",
                id = "",
                isSample = false,
                source = Source.Reminder("t1:1780000000000"),
            ),
        ).inOrder()

        val link = published().first()
        val first = (links.match(link) as PlanRoute).request!!.id
        val second = (links.match(link) as PlanRoute).request!!.id
        assertThat(first).isNotEqualTo(second)
    }

    @Test
    fun `day 가 붙거나 진입 값이 없는 이전 링크도 해석된다`() {
        assertThat(requestOf("untangle-widget://task/t1?remaining=3&day=2026-06-02&is_sample=true"))
            .isEqualTo(PlanRequest.OpenTask(taskId = "t1", id = "", isSample = true, source = Source.Widget(3)))
        assertThat(requestOf("untangle-widget://task/t1?day=2026-06-02"))
            .isEqualTo(PlanRequest.OpenTask(taskId = "t1", id = "", isSample = false, source = Source.Widget(null)))
        assertThat(requestOf("untangle-widget://task/t1"))
            .isEqualTo(PlanRequest.OpenTask(taskId = "t1", id = "", isSample = false, source = Source.Widget(null)))
        assertThat(requestOf("untangle-widget://home"))
            .isEqualTo(PlanRequest.ShowToday(id = "", source = Source.Widget(null)))
        assertThat(requestOf("untangle-widget://add"))
            .isEqualTo(PlanRequest.AddToday(id = "", source = Source.Widget(null)))
        assertThat(requestOf("untangle-reminder://task/t1"))
            .isEqualTo(PlanRequest.OpenTask(taskId = "t1", id = "", isSample = false, source = Source.Reminder(null)))
        assertThat(requestOf("untangle-reminder://task/t1?reservation_id=t1%3A1780000000000")).isEqualTo(
            PlanRequest.OpenTask(
                taskId = "t1",
                id = "",
                isSample = false,
                source = Source.Reminder("t1:1780000000000"),
            ),
        )
    }

    @Test
    fun `경로 변수의 값을 디코딩한다`() {
        val decoded = requestOf("untangle-widget://task/a%20b?remaining=1&is_sample=false") as PlanRequest.OpenTask
        assertThat(decoded.taskId).isEqualTo("a b")

        val roundTrip = requestOf(links.task("a b", EntrySource.WIDGET, remainingCount = 1)) as PlanRequest.OpenTask
        assertThat(roundTrip.taskId).isEqualTo("a b")
    }

    @Test
    fun `할 일 ID 가 빈 링크는 해석되지 않는다`() {
        listOf(
            "untangle-widget://task/?remaining=3&is_sample=true",
            "untangle-reminder://task/",
            "untangle-reminder://task/%20",
        ).forEach { assertWithMessage(it).that(links.match(it.toUri())).isNull() }
    }

    @Test
    fun `발행 링크 하나에 변수가 있는 경로가 둘 이상 맞지 않는다`() {
        val uris = published() + "untangle-widget://task/t1?remaining=3&day=2026-06-02&is_sample=true".toUri()
        uris.forEach { uri ->
            val matched = links.routes
                .filter { (_, matcher) -> matcher.match(DeepLinkRequest(uri)) != null }
                .map { (pattern, _) -> pattern }
            assertWithMessage(uri.toString()).that(matched.count { '{' in it }).isAtMost(1)
        }
    }

    @Test
    fun `계획 탭 패턴에 없는 링크는 해석되지 않는다`() {
        listOf(
            "untangle-widget://settings",
            "untangle-widget://task/t1/extra",
            "untangle-reminder://home",
            "https://untangle.ai.kr/task/t1",
        ).forEach { assertWithMessage(it).that(links.match(it.toUri())).isNull() }
    }
}
