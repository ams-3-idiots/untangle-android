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
        assertThat(links.list(Source.Push("notice", "n1")).toString())
            .isEqualTo("untangle://notice?source=push&campaign_id=n1&kind=notice")
        assertThat(links.list(Source.Push("notice", null)).toString())
            .isEqualTo("untangle://notice?source=push&kind=notice")
    }

    @Test
    fun `만든 링크를 핸들러에 넘기면 같은 푸시 출처를 실은 소식 키가 나온다`() {
        assertThat(links.match(links.list(Source.Push("notice", "n1"))))
            .isEqualTo(NoticeNavKey(Source.Push("notice", "n1")))
        assertThat(links.match(links.list(Source.Push("notice", null))))
            .isEqualTo(NoticeNavKey(Source.Push("notice", null)))
    }

    @Test
    fun `source 가 push 가 아니거나 kind 가 없는 소식 링크는 출처 없이 목록만 연다`() {
        assertThat(links.match("untangle://notice".toUri())).isEqualTo(NoticeNavKey())
        assertThat(links.match("untangle://notice?source=push".toUri())).isEqualTo(NoticeNavKey())
        assertThat(links.match("untangle://notice?source=widget&kind=notice".toUri())).isEqualTo(NoticeNavKey())
    }

    @Test
    fun `다른 host 나 경로가 붙은 링크는 맞지 않는다`() {
        assertThat(links.match("untangle://plan?source=push&kind=notice".toUri())).isNull()
        assertThat(links.match("untangle://notice/1".toUri())).isNull()
    }
}
