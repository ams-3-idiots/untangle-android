package com.untangle.feature.plan.entry

import android.net.Uri
import androidx.core.net.toUri
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.untangle.core.deeplink.Source
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.request.PlanRequest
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
    )

    private val publishedRequests = listOf(
        PlanRequest.ShowToday(id = "", source = Source.Widget(3)),
        PlanRequest.AddToday(id = "", source = Source.Widget(3)),
        PlanRequest.OpenTask(taskId = "t1", id = "", isSample = true, source = Source.Widget(3)),
        PlanRequest.OpenTask(taskId = "t1", id = "", isSample = false, source = Source.Reminder("t1:1780000000000")),
    )

    private val nonTaskLinks = listOf(
        "untangle://plan/tasks/add",
        "untangle://plan/tasks/add?source=widget",
        "untangle://plan",
        "untangle://plan/tasks/",
        "untangle-widget://home",
        "untangle-reminder://task/",
        "untangle-reminder://task/%20",
        "https://untangle.ai.kr/task/t1",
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
    fun `위젯과 알림이 만드는 링크 넷은 untangle scheme 한 형식이고 source 가 맨 앞이다`() {
        assertThat(published().map { it.toString() }).containsExactly(
            "untangle://plan?source=widget&remaining=3",
            "untangle://plan/tasks/add?source=widget&remaining=3",
            "untangle://plan/tasks/t1?source=widget&is_sample=true&remaining=3",
            "untangle://plan/tasks/t1?source=notification&is_sample=false&reservation_id=t1%3A1780000000000",
        ).inOrder()
    }

    @Test
    fun `값이 없는 파라미터는 쓰지 않고 나머지는 키 이름순으로 붙인다`() {
        assertThat(links.today(Source.Widget(null)).toString()).isEqualTo("untangle://plan?source=widget")
        val reminderWithoutId = links.task("t1", isSample = false, source = Source.Reminder(null))
        assertThat(reminderWithoutId.toString())
            .isEqualTo("untangle://plan/tasks/t1?source=notification&is_sample=false")
    }

    @Test
    fun `만든 링크는 모두 source 파라미터를 가진다`() {
        published().forEach { assertWithMessage(it.toString()).that(it.getQueryParameter("source")).isNotNull() }
    }

    @Test
    fun `만든 링크 넷을 핸들러에 넘기면 같은 요청과 진입 값이 나온다`() {
        assertThat(published().map(::requestOf)).containsExactlyElementsIn(publishedRequests).inOrder()

        val link = published().first()
        val first = requireNotNull((links.match(link) as PlanRoute).request).id
        val second = requireNotNull((links.match(link) as PlanRoute).request).id
        assertThat(first).isNotEqualTo(second)
    }

    @Test
    fun `옛 링크 넷도 새 링크와 같은 요청과 진입 값으로 해석된다`() {
        val legacy = listOf(
            "untangle-widget://home?remaining=3",
            "untangle-widget://add?remaining=3",
            "untangle-widget://task/t1?remaining=3&is_sample=true",
            "untangle-reminder://task/t1?reservation_id=t1%3A1780000000000&is_sample=false",
        )
        assertThat(legacy.map(::requestOf)).containsExactlyElementsIn(publishedRequests).inOrder()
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
            "untangle://plan/tasks/add" to add(null),
            "untangle://plan/tasks/add?source=foo" to add(null),
            "untangle://plan/tasks/add?source=" to add(null),
            "untangle://plan/tasks/add?source=notification" to add(null),
            "untangle://plan/tasks/add?source=widget" to add(Source.Widget(null)),
            "untangle://plan/tasks/t1" to task(null),
            "untangle://plan/tasks/t1?source=foo" to task(null),
            "untangle://plan/tasks/t1?source=" to task(null),
            "untangle://plan/tasks/t1?source=notification" to task(Source.Reminder(null)),
            "untangle://plan/tasks/t1?source=widget" to task(Source.Widget(null)),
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
        val uris = published() + links.alarmUri("t1") + links.legacyAlarmUri("t1") + listOf(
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
    fun `알람 URI 는 쿼리 없이 경로에 할 일 ID 를 인코딩해 싣는다`() {
        assertThat(links.alarmUri("t1").toString()).isEqualTo("untangle://plan/tasks/t1")
        assertThat(links.alarmUri("t1").query).isNull()
        assertThat(links.alarmUri("a b").toString()).isEqualTo("untangle://plan/tasks/a%20b")
    }

    @Test
    fun `옛 알람 URI 는 지난 빌드가 예약한 문자열과 모든 ID 에서 같다`() {
        listOf(
            "t1" to "untangle-reminder://task/t1",
            "0b2f6c1e-5a3d-4e7b-9c81-2d4f6a8b0c13" to "untangle-reminder://task/0b2f6c1e-5a3d-4e7b-9c81-2d4f6a8b0c13",
            "sample-reminder" to "untangle-reminder://task/sample-reminder",
            "a b" to "untangle-reminder://task/a b",
            "t1:1780000000000" to "untangle-reminder://task/t1:1780000000000",
            "100%" to "untangle-reminder://task/100%",
        ).forEach { (id, expected) ->
            assertWithMessage(id).that(links.legacyAlarmUri(id)).isEqualTo(expected.toUri())
        }
    }

    @Test
    fun `알람 URI 에서 할 일 ID 를 꺼내면 만들 때의 ID 가 나온다`() {
        listOf("t1", "a b", "t1:1780000000000").forEach {
            assertWithMessage(it).that(links.taskIdOf(links.alarmUri(it))).isEqualTo(it)
        }
        listOf("t1", "0b2f6c1e-5a3d-4e7b-9c81-2d4f6a8b0c13", "sample-reminder", "a b").forEach {
            assertWithMessage(it).that(links.taskIdOf(links.legacyAlarmUri(it))).isEqualTo(it)
        }
    }

    @Test
    fun `할 일 링크가 아니거나 ID 가 비면 할 일 ID 가 null 이다`() {
        nonTaskLinks.forEach { assertWithMessage(it).that(links.taskIdOf(it.toUri())).isNull() }
    }

    @Test
    fun `할 일 ID 를 꺼내는 규칙과 요청으로 해석하는 규칙이 갈라지지 않는다`() {
        val legacy = listOf(
            "untangle-widget://home?remaining=3",
            "untangle-widget://add?remaining=3",
            "untangle-widget://task/t1?remaining=3&is_sample=true",
            "untangle-reminder://task/t1?reservation_id=t1%3A1780000000000&is_sample=false",
            "untangle-widget://task/?remaining=3&is_sample=true",
        )
        val uris = published() + links.alarmUri("t1") + links.legacyAlarmUri("t1") +
            (legacy + nonTaskLinks).map { it.toUri() }
        uris.forEach { uri ->
            assertWithMessage(uri.toString())
                .that(links.taskIdOf(uri))
                .isEqualTo((requestOf(uri) as? PlanRequest.OpenTask)?.taskId)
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
