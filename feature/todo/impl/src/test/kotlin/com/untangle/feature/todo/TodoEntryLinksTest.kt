package com.untangle.feature.todo

import android.net.Uri
import androidx.core.net.toUri
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.Source
import com.untangle.feature.todo.api.TodoNavKey
import com.untangle.feature.todo.api.TodoRequest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TodoEntryLinksTest {

    private val links = TodoEntryLinks()
    private val inbox = Source.Widget(remainingCount = 2, kind = "inbox")

    private fun requestOf(uri: Uri): TodoRequest? {
        val request = (links.match(uri) as TodoNavKey?)?.request ?: return null
        assertThat(request.id).isNotEmpty()
        return when (request) {
            is TodoRequest.ShowInbox -> request.copy(id = "")
            is TodoRequest.Add -> request.copy(id = "")
        }
    }

    private fun requestOf(link: String): TodoRequest? = requestOf(link.toUri())

    @Test
    fun `위젯이 만드는 할 일 탭 링크 둘은 untangle scheme 의 todo host 이고 source 가 맨 앞이다`() {
        assertThat(links.inbox(inbox).toString()).isEqualTo("untangle://todo?source=widget&remaining=2&widget_kind=inbox")
        assertThat(links.add(Source.Widget(null, "inbox")).toString())
            .isEqualTo("untangle://todo/tasks/add?source=widget&widget_kind=inbox")
    }

    @Test
    fun `만든 링크를 해석하면 같은 요청과 진입 값이 나오고 해석마다 새 id 를 갖는다`() {
        assertThat(requestOf(links.inbox(inbox))).isEqualTo(TodoRequest.ShowInbox(id = "", source = inbox))
        assertThat(requestOf(links.add(inbox))).isEqualTo(TodoRequest.Add(id = "", source = inbox))

        val first = requireNotNull((links.match(links.add(inbox)) as TodoNavKey).request).id
        val second = requireNotNull((links.match(links.add(inbox)) as TodoNavKey).request).id
        assertThat(first).isNotEqualTo(second)
    }

    @Test
    fun `출처가 위젯이 아니거나 위젯 종류가 빠진 링크는 출처 없이 같은 목적지를 연다`() {
        listOf(
            "untangle://todo/tasks/add",
            "untangle://todo/tasks/add?source=notification&widget_kind=inbox",
            "untangle://todo/tasks/add?source=widget",
        ).forEach { assertThat(requestOf(it)).isEqualTo(TodoRequest.Add(id = "", source = null)) }
        assertThat(requestOf("untangle://todo?source=other")).isEqualTo(TodoRequest.ShowInbox(id = "", source = null))
    }

    @Test
    fun `위젯 종류는 검사하지 않고 실린 값 그대로 나른다`() {
        assertThat(requestOf("untangle://todo/tasks/add?source=widget&widget_kind=unknown"))
            .isEqualTo(TodoRequest.Add(id = "", source = Source.Widget(null, "unknown")))
    }

    @Test
    fun `할 일 탭 밖의 링크와 할 일 id 를 실은 링크는 맞추지 않는다`() {
        listOf("untangle://plan", "untangle://plan/tasks/add", "untangle://todo/tasks/t1", "untangle-widget://home")
            .forEach { assertThat(links.match(it.toUri())).isNull() }
    }
}
