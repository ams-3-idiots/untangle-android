package com.untangle.feature.notice

import android.net.Uri
import androidx.core.net.toUri
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import androidx.navigation3.runtime.deeplink.DeepLinkUri
import androidx.navigation3.runtime.deeplink.UriDeepLinkMatcher
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.core.deeplink.NoticeLinks
import com.untangle.core.deeplink.Source
import com.untangle.feature.notice.api.NoticeNavKey
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable

@Serializable
internal data object NoticeLink

@Singleton
internal class NoticeEntryLinks @Inject constructor() : NoticeLinks, EntryLinkHandler {

    private val matcher = UriDeepLinkMatcher(DeepLinkUri(LIST), NoticeLink.serializer())

    override val patterns: List<String> = listOf(LIST)

    override fun list(source: Source.Push): Uri =
        LIST.toUri().buildUpon().apply {
            appendQueryParameter(SOURCE, source.value)
            source.campaignId?.let { appendQueryParameter(CAMPAIGN_ID, it) }
            appendQueryParameter(KIND, source.kind)
        }.build()

    override fun match(uri: Uri): NavKey? {
        matcher.match(DeepLinkRequest(uri)) ?: return null
        return NoticeNavKey(pushSourceOf(uri))
    }

    // MainActivity 가 외부 앱에도 열려 있어 source 에 임의 값이 온다. kind 가 빠지면 출처를 모르는 링크로 읽어 목록만 연다.
    private fun pushSourceOf(uri: Uri): Source.Push? {
        val kind = uri.getQueryParameter(KIND) ?: return null
        return Source.Push(kind, uri.getQueryParameter(CAMPAIGN_ID))
            .takeIf { it.value == uri.getQueryParameter(SOURCE) }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface NoticeEntryLinkModule {
    @Binds
    fun noticeLinks(impl: NoticeEntryLinks): NoticeLinks

    @Binds
    @IntoSet
    fun noticeEntryLinkHandler(impl: NoticeEntryLinks): EntryLinkHandler
}

private const val LIST = "untangle://notice"

private const val SOURCE = "source"
private const val KIND = "kind"
private const val CAMPAIGN_ID = "campaign_id"
