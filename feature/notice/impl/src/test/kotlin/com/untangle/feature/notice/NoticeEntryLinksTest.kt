package com.untangle.feature.notice

import androidx.core.net.toUri
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.Source
import com.untangle.feature.notice.api.NoticeNavKey
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoticeEntryLinksTest {

    private val links = NoticeEntryLinks()

    @Test
    fun `푸시 출처로 만든 소식 목록 링크는 untangle scheme 한 형식이고 source 가 맨 앞이다`() {
        assertThat(links.list(Source.Push("personal_notice", "n1")).toString())
            .isEqualTo("untangle://notices?source=push&campaign_type=personal_notice&notification_id=n1")
    }

    @Test
    fun `만든 링크를 핸들러에 넘기면 같은 푸시 출처와 매번 새 id 를 실은 요청의 소식 키가 나온다`() {
        val source = Source.Push("personal_notice", "n1")
        val link = links.list(source)

        val first = (links.match(link) as NoticeNavKey).request
        val second = (links.match(link) as NoticeNavKey).request

        assertThat(first?.source).isEqualTo(source)
        assertThat(second?.source).isEqualTo(source)
        assertThat(first?.id).isNotEmpty()
        assertThat(first?.id).isNotEqualTo(second?.id)
    }

    @Test
    fun `요청이 다르거나 없어도 소식 키는 같은 목적지다`() {
        val link = links.list(Source.Push("personal_notice", "n1"))

        assertThat(links.match(link)).isEqualTo(NoticeNavKey())
        assertThat(links.match(link)).isEqualTo(links.match(link))
        assertThat(links.match(link).hashCode()).isEqualTo(NoticeNavKey().hashCode())
    }

    @Test
    fun `source 가 push 가 아니거나 campaign_type 이나 notification_id 가 없는 소식 링크는 출처 없이 목록만 연다`() {
        assertThat(links.match("untangle://notices".toUri())).isEqualTo(NoticeNavKey())
        assertThat(links.match("untangle://notices?source=push".toUri())).isEqualTo(NoticeNavKey())
        assertThat(links.match("untangle://notices?source=push&campaign_type=personal_notice".toUri())).isEqualTo(NoticeNavKey())
        assertThat(links.match("untangle://notices?source=push&notification_id=n1".toUri())).isEqualTo(NoticeNavKey())
        assertThat(links.match("untangle://notices?source=widget&campaign_type=personal_notice&notification_id=n1".toUri()))
            .isEqualTo(NoticeNavKey())
    }

    @Test
    fun `다른 host 나 경로가 붙은 링크는 맞지 않는다`() {
        assertThat(links.match("untangle://plan?source=push&campaign_type=personal_notice&notification_id=n1".toUri())).isNull()
        assertThat(links.match("untangle://notice".toUri())).isNull()
        assertThat(links.match("untangle://notices/1".toUri())).isNull()
    }
}
