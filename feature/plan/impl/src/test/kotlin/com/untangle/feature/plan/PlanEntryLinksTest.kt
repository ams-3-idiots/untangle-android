package com.untangle.feature.plan

import android.net.Uri
import androidx.core.net.toUri
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.untangle.core.deeplink.Source
import com.untangle.feature.plan.api.PlanRequest
import com.untangle.feature.plan.api.PlanNavKey
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlanEntryLinksTest {

    private val links = PlanEntryLinks()

    private fun published(): List<Uri> = listOf(
        links.today(Source.Widget(3)),
        links.add(Source.Widget(3)),
        links.task("t1", isSample = true, source = Source.Widget(3)),
        links.task("t1", isSample = false, source = Source.Reminder("t1:1780000000000")),
        links.today(Source.Push("plan_nudge", "c1")),
    )

    private val publishedRequests = listOf(
        PlanRequest.ShowToday(id = "", source = Source.Widget(3)),
        PlanRequest.AddToday(id = "", source = Source.Widget(3)),
        PlanRequest.OpenTask(taskId = "t1", id = "", isSample = true, source = Source.Widget(3)),
        PlanRequest.OpenTask(taskId = "t1", id = "", isSample = false, source = Source.Reminder("t1:1780000000000")),
        PlanRequest.ShowToday(id = "", source = Source.Push("plan_nudge", "c1")),
    )

    private fun requestOf(uri: Uri): PlanRequest? {
        val request = (links.match(uri) as PlanNavKey?)?.request ?: return null
        assertThat(request.id).isNotEmpty()
        return when (request) {
            is PlanRequest.ShowToday -> request.copy(id = "")
            is PlanRequest.AddToday -> request.copy(id = "")
            is PlanRequest.OpenTask -> request.copy(id = "")
            is PlanRequest.ShowDay -> request.copy(id = "")
        }
    }

    private fun requestOf(link: String): PlanRequest? = requestOf(link.toUri())

    @Test
    fun `위젯과 알림과 푸시가 만드는 링크 다섯은 untangle scheme 한 형식이고 source 가 맨 앞이다`() {
        assertThat(published().map { it.toString() }).containsExactly(
            "untangle://plan?source=widget&remaining=3&widget_kind=today",
            "untangle://plan/tasks/add?source=widget&remaining=3&widget_kind=today",
            "untangle://plan/tasks/t1?source=widget&is_sample=true&remaining=3&widget_kind=today",
            "untangle://plan/tasks/t1?source=notification&is_sample=false&reservation_id=t1%3A1780000000000",
            "untangle://plan?source=push&campaign_id=c1&kind=plan_nudge",
        ).inOrder()
    }

    @Test
    fun `값이 없는 파라미터는 쓰지 않고 나머지는 키 이름순으로 붙인다`() {
        assertThat(links.today(Source.Widget(null)).toString())
            .isEqualTo("untangle://plan?source=widget&widget_kind=today")
        val reminderWithoutId = links.task("t1", isSample = false, source = Source.Reminder(null))
        assertThat(reminderWithoutId.toString())
            .isEqualTo("untangle://plan/tasks/t1?source=notification&is_sample=false")
    }

    @Test
    fun `만든 링크는 모두 source 파라미터를 가진다`() {
        published().forEach { assertWithMessage(it.toString()).that(it.getQueryParameter("source")).isNotNull() }
    }

    @Test
    fun `만든 링크 다섯을 핸들러에 넘기면 같은 요청과 진입 값이 나온다`() {
        assertThat(published().map(::requestOf)).containsExactlyElementsIn(publishedRequests).inOrder()

        val link = published().first()
        val first = requireNotNull((links.match(link) as PlanNavKey).request).id
        val second = requireNotNull((links.match(link) as PlanNavKey).request).id
        assertThat(first).isNotEqualTo(second)
    }

    @Test
    fun `위젯 링크는 그 위젯의 종류를 싣고 해석하면 같은 종류로 돌아온다`() {
        assertThat(links.today(Source.Widget(3, "calendar_day")).toString())
            .isEqualTo("untangle://plan?source=widget&remaining=3&widget_kind=calendar_day")
        assertThat(requestOf(links.add(Source.Widget(null, "inbox"))))
            .isEqualTo(PlanRequest.AddToday(id = "", source = Source.Widget(null, "inbox")))
        // + 위젯은 오늘 위젯의 + 와 같은 진입이고 종류로만 갈린다. 날짜와 남은 개수는 싣지 않는다.
        assertThat(links.add(Source.Widget(null, "add")).toString())
            .isEqualTo("untangle://plan/tasks/add?source=widget&widget_kind=add")
        assertThat(links.add(Source.Widget(2)).toString())
            .isEqualTo("untangle://plan/tasks/add?source=widget&remaining=2&widget_kind=today")
    }

    @Test
    fun `푸시 링크는 campaign_id 가 없으면 싣지 않고 해석하면 kind 만 가진 푸시 출처로 돌아온다`() {
        assertThat(links.today(Source.Push("plan_nudge", null)).toString())
            .isEqualTo("untangle://plan?source=push&kind=plan_nudge")
        assertThat(requestOf(links.today(Source.Push("plan_nudge", null))))
            .isEqualTo(PlanRequest.ShowToday(id = "", source = Source.Push("plan_nudge", null)))
    }

    @Test
    fun `종류가 없는 위젯 링크는 오늘 위젯으로 해석된다`() {
        assertThat(requestOf("untangle://plan?source=widget&remaining=3"))
            .isEqualTo(PlanRequest.ShowToday(id = "", source = Source.Widget(3, "today")))
    }

    @Test
    fun `옛 링크 넷도 새 링크와 같은 요청과 진입 값으로 해석된다`() {
        val legacy = listOf(
            "untangle-widget://home?remaining=3",
            "untangle-widget://add?remaining=3",
            "untangle-widget://task/t1?remaining=3&is_sample=true",
            "untangle-reminder://task/t1?reservation_id=t1%3A1780000000000&is_sample=false",
        )
        // 푸시 링크는 옛 scheme 이 없다.
        assertThat(legacy.map(::requestOf)).containsExactlyElementsIn(publishedRequests.take(4)).inOrder()
    }

    @Test
    fun `추가 시트 링크는 할 일 열기가 아니라 추가 시트로 해석된다`() {
        assertThat(requestOf("untangle://plan/tasks/add?source=widget&remaining=3"))
            .isEqualTo(PlanRequest.AddToday(id = "", source = Source.Widget(3)))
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

        val decodedNew = requestOf("untangle://plan/tasks/a%20b?source=widget") as PlanRequest.OpenTask
        assertThat(decodedNew.taskId).isEqualTo("a b")

        val roundTrip = requestOf(links.task("a b", isSample = false, source = Source.Widget(1))) as PlanRequest.OpenTask
        assertThat(roundTrip.taskId).isEqualTo("a b")
    }

    @Test
    fun `할 일 ID 가 빈 링크는 해석되지 않는다`() {
        listOf(
            "untangle://plan/tasks/?source=widget",
            "untangle-widget://task/?remaining=3&is_sample=true",
            "untangle-reminder://task/",
            "untangle-reminder://task/%20",
        ).forEach { assertWithMessage(it).that(links.match(it.toUri())).isNull() }
    }

    @Test
    fun `source 가 없거나 모르거나 그 출처가 만들지 않는 링크면 진입 값 없이 같은 요청이 된다`() {
        fun today(source: Source?) = PlanRequest.ShowToday(id = "", source = source)
        fun add(source: Source?) = PlanRequest.AddToday(id = "", source = source)
        fun task(source: Source?) = PlanRequest.OpenTask(taskId = "t1", id = "", isSample = false, source = source)

        mapOf(
            "untangle://plan" to today(null),
            "untangle://plan?source=foo" to today(null),
            "untangle://plan?source=" to today(null),
            "untangle://plan?source=notification" to today(null),
            "untangle://plan?source=widget" to today(Source.Widget(null)),
            "untangle://plan?source=push" to today(null),
            "untangle://plan?source=push&kind=plan_nudge" to today(Source.Push("plan_nudge", null)),
            "untangle://plan/tasks/add" to add(null),
            "untangle://plan/tasks/add?source=foo" to add(null),
            "untangle://plan/tasks/add?source=" to add(null),
            "untangle://plan/tasks/add?source=notification" to add(null),
            "untangle://plan/tasks/add?source=widget" to add(Source.Widget(null)),
            "untangle://plan/tasks/add?source=push&kind=plan_nudge" to add(null),
            "untangle://plan/tasks/t1" to task(null),
            "untangle://plan/tasks/t1?source=foo" to task(null),
            "untangle://plan/tasks/t1?source=" to task(null),
            "untangle://plan/tasks/t1?source=notification" to task(Source.Reminder(null)),
            "untangle://plan/tasks/t1?source=widget" to task(Source.Widget(null)),
            "untangle://plan/tasks/t1?source=push&kind=plan_nudge" to task(null),
        ).forEach { (link, expected) -> assertWithMessage(link).that(requestOf(link)).isEqualTo(expected) }
    }

    @Test
    fun `scheme 은 대소문자를 가리지 않고 옛 scheme 은 source 파라미터가 아니라 scheme 으로 출처를 정한다`() {
        assertThat(requestOf("UNTANGLE://plan/tasks/t1?source=notification"))
            .isEqualTo(PlanRequest.OpenTask(taskId = "t1", id = "", isSample = false, source = Source.Reminder(null)))
        assertThat(requestOf("untangle-widget://task/t1?source=notification&remaining=3"))
            .isEqualTo(PlanRequest.OpenTask(taskId = "t1", id = "", isSample = false, source = Source.Widget(3)))
        assertThat(requestOf("untangle-reminder://task/t1?source=widget&reservation_id=r1"))
            .isEqualTo(PlanRequest.OpenTask(taskId = "t1", id = "", isSample = false, source = Source.Reminder("r1")))
    }

    @Test
    fun `발행 링크 하나에 변수가 있는 경로가 둘 이상 맞지 않는다`() {
        val uris = published() + listOf(
            "untangle-widget://home?remaining=3",
            "untangle-widget://add?remaining=3",
            "untangle-widget://task/t1?remaining=3&is_sample=true",
            "untangle-reminder://task/t1?reservation_id=t1%3A1780000000000&is_sample=false",
            "untangle-widget://task/t1?remaining=3&day=2026-06-02&is_sample=true",
        ).map { it.toUri() }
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
            "untangle://plan/extra",
            "untangle://todo",
            "untangle://plan/tasks/t1/extra",
        ).forEach { assertWithMessage(it).that(links.match(it.toUri())).isNull() }
    }
}
