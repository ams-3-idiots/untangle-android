package com.untangle.feature.chat

import androidx.core.net.toUri
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.Source
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.chat.api.ChatRequest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatEntryLinksTest {

    private val links = ChatEntryLinks()

    private fun requestOf(link: String): ChatRequest.StartMic? {
        val request = (links.match(link.toUri()) as ChatNavKey?)?.request as ChatRequest.StartMic? ?: return null
        assertThat(request.id).isNotEmpty()
        return request.copy(id = "")
    }

    @Test
    fun `마이크 위젯 링크는 untangle scheme 한 형식이고 열고 듣기 요청으로 읽힌다`() {
        val link = links.voice(Source.Widget(remainingCount = null, kind = "voice")).toString()

        assertThat(link).isEqualTo("untangle://chat/voice?source=widget&widget_kind=voice")
        assertThat(requestOf(link)).isEqualTo(ChatRequest.StartMic(id = "", source = "widget", widgetKind = "voice"))
    }

    @Test
    fun `읽을 때마다 새 요청 id를 만든다`() {
        val uri = "untangle://chat/voice?source=widget".toUri()

        assertThat((links.match(uri) as ChatNavKey).request?.id).isNotEqualTo((links.match(uri) as ChatNavKey).request?.id)
    }

    @Test
    fun `종류가 빠진 위젯 링크는 마이크 위젯 진입이다`() {
        assertThat(requestOf("untangle://chat/voice?source=widget"))
            .isEqualTo(ChatRequest.StartMic(id = "", source = "widget", widgetKind = "voice"))
    }

    @Test
    fun `source가 없거나 모르는 값이면 듣기는 요청하되 위젯 진입으로 세지 않는다`() {
        val unknown = ChatRequest.StartMic(id = "", source = "link", widgetKind = null)

        assertThat(requestOf("untangle://chat/voice")).isEqualTo(unknown)
        assertThat(requestOf("untangle://chat/voice?source=other&widget_kind=voice")).isEqualTo(unknown)
    }

    @Test
    fun `위젯 종류는 검사하지 않고 실린 값 그대로 나른다`() {
        assertThat(requestOf("untangle://chat/voice?source=widget&widget_kind=nope"))
            .isEqualTo(ChatRequest.StartMic(id = "", source = "widget", widgetKind = "nope"))
    }

    @Test
    fun `chat host의 다른 경로와 다른 host는 받지 않는다`() {
        assertThat(links.match("untangle://chat".toUri())).isNull()
        assertThat(links.match("untangle://chat/voice/extra".toUri())).isNull()
        assertThat(links.match("untangle://plan".toUri())).isNull()
        assertThat(links.match("untangle-widget://chat/voice".toUri())).isNull()
    }
}
