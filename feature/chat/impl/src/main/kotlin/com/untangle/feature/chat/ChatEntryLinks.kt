package com.untangle.feature.chat

import android.net.Uri
import androidx.core.net.toUri
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import androidx.navigation3.runtime.deeplink.DeepLinkUri
import androidx.navigation3.runtime.deeplink.UriDeepLinkMatcher
import com.untangle.core.deeplink.ChatLinks
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.core.deeplink.Source
import com.untangle.core.deeplink.WidgetKind
import com.untangle.core.navigation.request.newRequestId
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.chat.api.ChatRequest
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable

@Serializable
internal data object VoiceLink

/** 링크는 듣기 시작까지만 싣는다 — 외부 앱도 같은 링크를 보낼 수 있어 글이나 할 일을 실으면 사용자 대신 AI에 보낸다. */
@Singleton
internal class ChatEntryLinks @Inject constructor() : ChatLinks, EntryLinkHandler {

    private val voice = UriDeepLinkMatcher(DeepLinkUri(VOICE), VoiceLink.serializer())

    override val patterns: List<String> = listOf(VOICE)

    override fun voice(source: Source.Widget): Uri =
        VOICE.toUri().buildUpon()
            .appendQueryParameter(SOURCE, source.value)
            .appendQueryParameter(WIDGET_KIND, source.kind.wire)
            .build()

    override fun match(uri: Uri): NavKey? {
        voice.match(DeepLinkRequest(uri)) ?: return null
        val widget = widgetOf(uri)
        return ChatNavKey(
            ChatRequest.StartMic(id = newRequestId(), source = widget?.value ?: SOURCE_LINK, widgetKind = widget?.kind?.wire),
        )
    }

    // 출처를 확인하지 못한 진입을 위젯 진입으로 세지 않는다. 종류가 빠진 위젯 링크는 이 링크를 여는 유일한 위젯의 것이다.
    private fun widgetOf(uri: Uri): Source.Widget? {
        val kind = uri.getQueryParameter(WIDGET_KIND).let { if (it == null) WidgetKind.Voice else WidgetKind.fromWire(it) }
        return kind?.let { Source.Widget(remainingCount = null, kind = it) }
            ?.takeIf { it.value == uri.getQueryParameter(SOURCE) }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface ChatEntryLinkModule {
    @Binds
    fun chatLinks(impl: ChatEntryLinks): ChatLinks

    @Binds
    @IntoSet
    fun chatEntryLinkHandler(impl: ChatEntryLinks): EntryLinkHandler
}

private const val VOICE = "untangle://chat/voice"
private const val SOURCE = "source"
private const val WIDGET_KIND = "widget_kind"
